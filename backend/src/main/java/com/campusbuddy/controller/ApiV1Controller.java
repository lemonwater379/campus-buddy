package com.campusbuddy.controller;

import com.campusbuddy.service.AttendanceService;
import com.campusbuddy.service.AuthService;
import com.campusbuddy.service.BuddyService;
import com.campusbuddy.service.CodedException;
import com.campusbuddy.service.ConflictException;
import com.campusbuddy.service.CreditService;
import com.campusbuddy.service.ForbiddenException;
import com.campusbuddy.service.GovernanceService;
import com.campusbuddy.service.IdempotencyService;
import com.campusbuddy.service.PasswordPolicy;
import com.campusbuddy.service.RateLimitException;
import com.campusbuddy.service.ValidationException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;

/**
 * /api/v1 统一接口层（阶段一，2026-11-15）。
 * 所有响应都经 ApiSupport 包成 {success,code,message,data,serverTime,traceId}，
 * ID 一律字符串化；列表按 {items,page,pageSize,size,total} 分页；
 * 写接口支持 Idempotency-Key 回执。业务规则与文案沿用旧 ApiController。
 */
@RestController
@RequestMapping("/api/v1")
public class ApiV1Controller {
    private static final Logger log = LoggerFactory.getLogger(ApiV1Controller.class);

    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final BuddyService buddy;
    private final IdempotencyService idem;
    private final ApiSupport support;
    /** 阶段二 CEM-08：签到 / 出勤 / 评价。 */
    private final AttendanceService attendance;
    /** 阶段三 CEM-10：信用查询。 */
    private final CreditService credit;
    /** 阶段四 CEM-09：平台治理（管理员 / 封禁 / 下架 / 举报 / 申诉 / 找回）。 */
    private final GovernanceService governance;
    /** 仅用于 /demo/reset 的自增序列重置分支（与 BuddyService 同一做法）。 */
    private final boolean mysql;
    /** 2026-11-17：封面图上传目录（相对路径按应用工作目录解析为绝对路径）。 */
    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    public ApiV1Controller(JdbcTemplate jdbc, AuthService auth, BuddyService buddy,
                           IdempotencyService idem, ApiSupport support,
                           AttendanceService attendance, CreditService credit,
                           GovernanceService governance) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.buddy = buddy;
        this.idem = idem;
        this.support = support;
        this.attendance = attendance;
        this.credit = credit;
        this.governance = governance;
        this.mysql = detectMysql(jdbc);
    }

    private static boolean detectMysql(JdbcTemplate jdbc) {
        try (var con = jdbc.getDataSource().getConnection()) {
            return con.getMetaData().getDatabaseProductName().toLowerCase().contains("mysql");
        } catch (Exception e) {
            throw new IllegalStateException("无法识别数据库产品", e);
        }
    }

    /**
     * G17：未登录（Bearer 缺失 / 会话过期 / 失效）专用异常。
     * 与上传接口既有口径一致，由 errorResponse 映射为 HTTP 401 + code=UNAUTHORIZED，
     * 供前端进入重新登录续接；其它业务错误仍沿用 IllegalStateException → 400。
     */
    public static class UnauthorizedException extends RuntimeException {
        public UnauthorizedException(String message) { super(message); }
    }

    private Long require(String authHeader) {
        Long id = auth.userId(authHeader);
        if (id == null) throw new UnauthorizedException("未登录");
        // 停用账号的旧 token 不能再操作：登录时拦停用只是第一道关，
        // token 发出后被停用的账号必须在每次鉴权时再查一次状态。
        var user = auth.me(id);
        if (!"ACTIVE".equals(user.get("status"))) throw new IllegalStateException("账号已停用");
        return id;
    }

    /**
     * 阶段四 CEM-09：管理员鉴权。未登录 / 停用同样按 403 处理（治理端点不向普通用户
     * 暴露业务细节）；非管理员由 GovernanceService.requireAdmin 抛 ForbiddenException。
     */
    private long requireAdmin(String h) {
        Long id = auth.userId(h);
        if (id == null) throw new ForbiddenException("未登录");
        var user = auth.me(id);
        if (!"ACTIVE".equals(user.get("status"))) throw new ForbiddenException("账号已停用");
        governance.requireAdmin(id);
        return id;
    }

    // ---- 统一错误映射 ----

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<String> handleConflict(ConflictException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<String> handleValidation(ValidationException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    public ResponseEntity<String> handleNotFound(EmptyResultDataAccessException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<String> handleForbidden(ForbiddenException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<String> handleUnauthorized(UnauthorizedException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleBusiness(IllegalStateException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(RateLimitException.class)
    public ResponseEntity<String> handleRateLimit(RateLimitException e) {
        return errorResponse(e);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> handleUnreadable(HttpMessageNotReadableException e) {
        return support.json(support.error("ERROR", "请求体格式不正确", null), HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<String> handleBadParam(MethodArgumentTypeMismatchException e) {
        return support.json(support.error("ERROR", "参数格式不正确", null), HttpStatus.BAD_REQUEST);
    }

    /** 2026-11-17：multipart 超限会被 Spring 在进入控制器前拦截，单独给明确文案。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<String> handleMaxUpload(MaxUploadSizeExceededException e) {
        String message = "图片不能超过 5MB";
        return support.json(support.error("VALIDATION", message,
                Map.of("fieldErrors", Map.of("file", message))), HttpStatus.BAD_REQUEST);
    }

    // 2026-11-18 批次1 F6 修复：这两个本地具体 handler 必须先于 Exception 兜底命中
    // （控制器本地 @ExceptionHandler 优先于 GlobalErrorAdvice）。
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<String> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException e) {
        return support.json(support.error("ERROR", "请求内容类型不支持", null), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<String> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return support.json(support.error("ERROR", "请求方法不支持", null), HttpStatus.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleOther(Exception e, HttpServletRequest req) {
        // 未被其它 @ExceptionHandler 匹配的异常：服务端记 ERROR（含 traceId 与堆栈），
        // 响应体用同一 traceId，便于从用户侧报错反查 journal。
        String traceId = UUID.randomUUID().toString();
        log.error("未处理异常 traceId={} {} {}", traceId, req.getMethod(), req.getRequestURI(), e);
        return support.json(support.error("ERROR", "服务器内部错误", null, traceId),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    /** 业务异常 → envelope。ValidationException 必须先于其父类 IllegalStateException 判断。 */
    private ResponseEntity<String> errorResponse(Throwable e) {
        if (e instanceof RateLimitException) {
            return support.json(support.error("TOO_MANY_ATTEMPTS", e.getMessage(), null),
                    HttpStatus.TOO_MANY_REQUESTS);
        }
        if (e instanceof ConflictException ce) {
            return support.json(support.error("CONFLICT", ce.getMessage(), ce.data()), HttpStatus.CONFLICT);
        }
        if (e instanceof ValidationException ve) {
            return support.json(support.error("VALIDATION", ve.getMessage(),
                    Map.of("fieldErrors", ve.fieldErrors())), HttpStatus.BAD_REQUEST);
        }
        // G17：未登录 → 401，与上传接口的 UNAUTHORIZED 口径保持一致。
        if (e instanceof UnauthorizedException) {
            return support.json(support.error("UNAUTHORIZED", e.getMessage(), null), HttpStatus.UNAUTHORIZED);
        }
        // CodedException 是 IllegalStateException 子类，必须先于其父类分支判断。
        if (e instanceof CodedException ce) {
            return support.json(support.error(ce.code(), ce.getMessage(), null), HttpStatus.BAD_REQUEST);
        }
        if (e instanceof EmptyResultDataAccessException) {
            // 查不到记录（不存在的活动 / 参与记录 / 邀请）是客户端错误，不应返回 500。
            return support.json(support.error("ERROR", "记录不存在", null), HttpStatus.BAD_REQUEST);
        }
        if (e instanceof ForbiddenException) {
            // 阶段四 CEM-09：无权限 / 未登录 / 账号停用 → 403。
            return support.json(support.error("FORBIDDEN", e.getMessage(), null), HttpStatus.FORBIDDEN);
        }
        if (e instanceof IllegalStateException) {
            return support.json(support.error("ERROR", e.getMessage(), null), HttpStatus.BAD_REQUEST);
        }
        return support.json(support.error("ERROR", "服务器内部错误", null),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    // ---- 幂等包装 ----

    /**
     * 写接口统一入口：带 {@code Idempotency-Key} 时，由 {@code IdempotencyService.execute()}
     * 按 (用户, 接口模板, 键) 先占位再执行；无键或空白键直接执行 handler。
     * 同键同请求摘要回放首次响应（状态码相同、body 逐字一致，含业务错误响应）；
     * 同键异摘要返回 409 {@code IDEMPOTENCY_CONFLICT}；
     * 同键同摘要遇到执行中占位且等待后仍未完成时，返回 409 {@code IDEMPOTENCY_IN_PROGRESS}。
     * handler 抛出的业务异常（限下方捕获集）先转成 envelope，再作为 {@code Outcome} 存储。
     */
    private ResponseEntity<String> idempotent(HttpServletRequest req, long userId, String endpointKey,
                                              String bodyJson,
                                              Supplier<ResponseEntity<String>> handler) {
        String key = req.getHeader("Idempotency-Key");
        if (key == null || key.isBlank()) return handler.get();
        String hash = ApiSupport.sha256(req.getMethod() + " " + req.getRequestURI() + "\n" + bodyJson);
        IdempotencyService.Result result = idem.execute(userId, endpointKey, key, hash, () -> {
            ResponseEntity<String> resp = handler.get();
            return new IdempotencyService.Outcome(resp.getStatusCode().value(),
                    resp.getBody() == null ? "" : resp.getBody());
        });
        return switch (result.kind()) {
            case EXECUTED, REPLAY -> support.raw(result.responseBody(), result.httpStatus());
            case CONFLICT -> support.json(support.error("IDEMPOTENCY_CONFLICT",
                    "同一幂等键对应了不同请求", null), HttpStatus.CONFLICT);
            case IN_PROGRESS -> support.json(support.error("IDEMPOTENCY_IN_PROGRESS",
                    "相同幂等键的请求正在处理中", null), HttpStatus.CONFLICT);
        };
    }

    private static boolean flag(Map<String, Object> body, String key) {
        if (body == null) return false;
        Object v = body.get(key);
        if (v instanceof Boolean b) return b;
        return v != null && "true".equalsIgnoreCase(v.toString());
    }

    // 确认字段省略或为 null 时，不等同于显式传 false。
    private static Boolean nullableBool(Map<String, Object> body, String key) {
        Object v = body == null ? null : body.get(key);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    // ---- 阶段四 CEM-09：治理返回体的 ID 字符串化 / body 取值小工具 ----

    /**
     * 治理新表的键不在 ApiSupport.ID_KEYS 内（id / activity_id / user_id 等已由其处理），
     * 服务层返回 Number，控制器在装 envelope 前统一转成字符串。
     */
    private static final String[] GOVERNANCE_ID_KEYS = {
            "decision_id", "complaint_id", "appeal_id", "attendance_id",
            "reviewer_id", "handler_id", "applicant_id", "subject_user_id",
            "result_decision_id", "previous_decision_id", "attendance_revision_id",
            "trigger_attendance_id", "lift_decision_id",
            // 审计行（governance_action）里的操作者 / 对象 ID，同样遵守“ID 一律字符串”契约。
            "actor_id", "target_id"
    };

    /** 复制一行并把指定键上的 Number 值转成字符串（不改动服务层返回的原 Map）。 */
    private static Map<String, Object> strIds(Map<String, Object> row, String... keys) {
        if (row == null) return null;
        Map<String, Object> out = new LinkedHashMap<>(row);
        for (String key : keys) {
            Object v = out.get(key);
            if (v instanceof Number n) out.put(key, n.toString());
        }
        return out;
    }

    /** 列表逐行处理治理相关 ID 键。 */
    private static List<Map<String, Object>> strIds(List<Map<String, Object>> rows) {
        if (rows == null) return List.of();
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) out.add(strIds(row, GOVERNANCE_ID_KEYS));
        return out;
    }

    /** 治理列表统一分页：先逐行字符串化新键，再按 page/pageSize 切片。 */
    private static Map<String, Object> pageGovernance(List<Map<String, Object>> rows,
                                                      Integer page, Integer pageSize) {
        int[] pp = ApiSupport.pagination(page, pageSize);
        return ApiSupport.page(strIds(rows), pp[0], pp[1]);
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null) return null;
        Object v = body.get(key);
        return v instanceof String s ? s : null;
    }

    private static Long longOf(Object v) {
        if (v instanceof Number n) return n.longValue();
        if (v instanceof String s && !s.isBlank()) {
            try { return Long.parseLong(s.trim()); } catch (NumberFormatException ignored) { }
        }
        return null;
    }

    private static Long num(Map<String, Object> body, String key) {
        return body == null ? null : longOf(body.get(key));
    }

    private static List<Long> evidenceIdsOf(Map<String, Object> body) {
        Object value = body == null ? null : body.get("evidence_ids");
        if (value == null && body != null) value = body.get("evidenceIds");
        if (value == null) return null;
        if (!(value instanceof List<?> list)) {
            throw new ValidationException("evidenceIds", "证据格式不正确");
        }
        List<Long> ids = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof String s) {
                try {
                    ids.add(Long.parseLong(s.trim()));
                } catch (NumberFormatException e) {
                    throw new ValidationException("evidenceIds", "证据格式不正确");
                }
            } else if (item instanceof Number n) {
                ids.add(n.longValue());
            } else {
                throw new ValidationException("evidenceIds", "证据格式不正确");
            }
        }
        return ids;
    }

    private static Integer intVal(Map<String, Object> body, String key) {
        Long v = num(body, key);
        return v == null ? null : v.intValue();
    }

    /** 必填的数值型 body 字段（缺失时报 400 而不是 NPE 500）。 */
    private static long requiredLong(Map<String, Object> body, String key) {
        Long v = num(body, key);
        if (v == null) throw new ValidationException(key, "缺少 " + key);
        return v;
    }

    // ---- 2026-11-17：活动封面图 ----

    /**
     * 取 body 里的封面地址，兼容 snake_case（cover_url）与 camelCase（coverUrl）。
     * 只接受字符串，其余类型按未提供处理。
     */
    private static String coverUrlOf(Map<String, Object> body) {
        if (body == null) return null;
        Object v = body.get("cover_url");
        if (!(v instanceof String)) v = body.get("coverUrl");
        return v instanceof String s ? s : null;
    }

    /**
     * 封面地址校验（创建与改封面共用）：只允许站内 /img/ 或 /uploads/ 开头的
     * 相对路径，防外链注入；长度不超过 255。空串 / null 表示未设或清除，返回 null。
     */
    private static String validateCoverUrl(String v) {
        if (v == null || v.isBlank()) return null;
        String s = v.trim();
        if (s.length() > 255 || !(s.startsWith("/img/") || s.startsWith("/uploads/")))
            throw new ValidationException("cover_url", "封面地址不合法");
        return s;
    }

    /**
     * 按文件头嗅探真实图片类型，只认 JPEG / PNG / GIF / WebP，不信扩展名与
     * Content-Type；返回规范扩展名，无法识别返回 null。
     */
    private static String sniffImageExt(byte[] b) {
        if (b == null || b.length < 4) return null;
        // JPEG：FF D8 FF
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF)
            return ".jpg";
        // PNG：89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N'
                && b[3] == 'G' && (b[4] & 0xFF) == 0x0D && (b[5] & 0xFF) == 0x0A
                && (b[6] & 0xFF) == 0x1A && (b[7] & 0xFF) == 0x0A)
            return ".png";
        // GIF："GIF8"
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8')
            return ".gif";
        // WebP："RIFF" + 偏移 8 处 "WEBP"
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')
            return ".webp";
        return null;
    }

    /** 上传目录绝对路径（相对路径按应用工作目录解析）。 */
    private Path resolveUploadDir() {
        Path path = Paths.get(uploadDir);
        if (!path.isAbsolute()) {
            path = Paths.get(System.getProperty("user.dir")).resolve(path);
        }
        return path.normalize().toAbsolutePath();
    }

    // ---- 健康 ----

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("server_time", LocalDateTime.now().toString());
        data.put("invite_ttl_seconds", buddy.inviteTtlSeconds());
        data.put("users", jdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class));
        data.put("activities", jdbc.queryForObject("SELECT COUNT(*) FROM activity", Integer.class));
        return support.json(support.ok(data), HttpStatus.OK);
    }

    // ---- 2026-11-17：封面图上传 ----

    /**
     * POST /api/v1/uploads/image（multipart/form-data，字段名 file）。
     * 须登录（未登录返回 HTTP 401，错误码为 UNAUTHORIZED）。
     * 只按文件头嗅探 JPEG / PNG / GIF / WebP，上限 5MB；UUID 命名落盘，
     * 返回 /uploads/&lt;文件名&gt; 供活动 cover_url 引用。上传不可回放，不包 idempotent()。
     */
    @PostMapping("/uploads/image")
    public ResponseEntity<String> uploadImage(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestHeader(value = "Authorization", required = false) String h) {
        Long me = auth.userId(h);
        if (me == null)
            return support.json(support.error("UNAUTHORIZED", "未登录", null), HttpStatus.UNAUTHORIZED);
        // 与 require() 同一停用检查：token 发出后被停用的账号也不能上传。
        if (!"ACTIVE".equals(auth.me(me).get("status")))
            return support.json(support.error("UNAUTHORIZED", "账号已停用", null), HttpStatus.UNAUTHORIZED);
        if (file == null || file.isEmpty())
            throw new ValidationException("file", "请选择要上传的图片");
        if (file.getSize() > 5L * 1024 * 1024)
            throw new ValidationException("file", "图片不能超过 5MB");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("图片读取失败，请重试");
        }
        String ext = sniffImageExt(bytes);
        if (ext == null)
            throw new ValidationException("file", "仅支持 JPG、PNG、WebP、GIF 图片");
        Path dir = resolveUploadDir();
        try {
            Files.createDirectories(dir);
            String name = UUID.randomUUID().toString().replace("-", "") + ext;
            Files.write(dir.resolve(name), bytes);
            return support.json(support.ok(Map.of("url", "/uploads/" + name)), HttpStatus.OK);
        } catch (IOException e) {
            throw new IllegalStateException("图片保存失败，请重试");
        }
    }

    // ---- 账号 ----

    @GetMapping("/auth/policy")
    public ResponseEntity<String> passwordPolicy() {
        return support.json(support.ok(PasswordPolicy.publicPolicy()), HttpStatus.OK);
    }

    @PostMapping({"/login", "/auth/login"})
    public ResponseEntity<String> login(@RequestBody Map<String, String> body) {
        String token = auth.login(body.get("account"), body.get("password"));
        if (token == null) throw new IllegalStateException("账号或密码错误");
        Long id = auth.userId("Bearer " + token);
        // 阶段四 CEM-09：登录响应附带治理状态（管理员标记 / 是否处于封禁）。
        Map<String, Object> user = new LinkedHashMap<>(auth.meForLogin(id));
        user.put("is_admin", governance.isAdmin(id));
        user.put("banned", governance.activeBan(id) != null);
        user.put("restricted", user.get("banned"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("user", user);
        return support.json(support.ok(data), HttpStatus.OK);
    }

    /** A1 序号1：服务端登出，只撤销 Authorization 中的当前令牌。 */
    @PostMapping("/auth/logout")
    public ResponseEntity<String> logout(
            @RequestHeader(value = "Authorization", required = false) String h) {
        auth.logout(h);
        return support.json(support.ok(Map.of()), HttpStatus.OK);
    }

    @PostMapping({"/register", "/auth/register"})
    public ResponseEntity<String> register(@RequestBody Map<String, String> body) {
        String account = body.get("account"), password = body.get("password");
        // 2026-11-18 批次1 F3：长度校验之外还要排除全空白——"    " 能过 4 位长度检查，
        // 会注册出无法正常使用、昵称也是空白的账号（探针 P1-B1-REG-05/06/10 实测 200）。
        if (account == null || account.length() < 4 || account.length() > 32 || account.isBlank())
            throw new IllegalStateException("账号需为 4-32 个非空白字符");
        PasswordPolicy.require(password, "password");
        // 旧代码不校验昵称长度，超长时数据库 CHECK 报错被 catch 全吞，
        // 统一误报为“账号已存在”。先校验，再按异常原因区分报错。
        String nickname = body.get("nickname");
        if (nickname == null || nickname.isBlank())
            nickname = account.codePoints().limit(30)
                    .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                    .toString();
        if (nickname.codePointCount(0, nickname.length()) < 1 || nickname.codePointCount(0, nickname.length()) > 30)
            throw new IllegalStateException("昵称需为 1-30 字");
        try {
            jdbc.update("INSERT INTO app_user(account, password_hash, nickname) VALUES (?,?,?)",
                    account, AuthService.hash(password), nickname);
        } catch (Exception e) {
            // 只有唯一约束冲突才是“账号已存在”，其他数据库错误不再冒充它。
            Throwable t = e;
            while (t != null) {
                String m = t.getMessage();
                // PostgreSQL 唯一冲突文案是 "duplicate key"，MySQL 是 "Duplicate entry ..."，
                // 统一按小写匹配，两库重复注册都报“账号已存在”。
                if (m != null) {
                    String lower = m.toLowerCase();
                    if (lower.contains("duplicate key") || lower.contains("duplicate entry"))
                        throw new IllegalStateException("账号已存在");
                }
                t = t.getCause();
            }
            throw new IllegalStateException("注册失败，请重试");
        }
        return support.json(support.ok(Map.of()), HttpStatus.OK);
    }

    @GetMapping("/me")
    public ResponseEntity<String> me(@RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        // 阶段四 CEM-09：与 /login 口径一致，附带 is_admin / banned；不放封禁详情。
        Map<String, Object> user = new LinkedHashMap<>(auth.me(me));
        user.put("is_admin", governance.isAdmin(me));
        user.put("banned", governance.activeBan(me) != null);
        user.put("restricted", user.get("banned"));
        return support.json(support.ok(Map.of("user", user)), HttpStatus.OK);
    }

    @GetMapping("/me/restrictions")
    public ResponseEntity<String> restrictions(@RequestHeader(value = "Authorization", required = false) String h) {
        return support.json(support.ok(governance.ownRestrictions(require(h))), HttpStatus.OK);
    }

    // 任务 10（2026-11-09）：改密码。登录态，传原密码 + 新密码；校验原密码、
    // 新密码符合 SDD 规则（8–64 位、含字母与数字）后更新散列并撤销全部旧会话
    // token（含当前 token，改完须重新登录）。注册接口不动。
    @PostMapping("/me/password")
    public ResponseEntity<String> changePassword(@RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/me/password", support.toJson(body), () -> {
            auth.changePassword(me, body.get("old_password"), body.get("new_password"));
            return support.json(support.ok(Map.of()), HttpStatus.OK);
        });
    }

    // 阶段一 A5：资料修改；A2a 序号2 增加联系方式。字段错误返回 VALIDATION + fieldErrors。
    @PatchMapping("/me/profile")
    public ResponseEntity<String> updateProfile(@RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        // 只提交 contact 时保留原昵称；显式提交的字段才参与校验与更新。
        boolean nicknameProvided = body != null && body.containsKey("nickname");
        String nickname = body != null && body.get("nickname") instanceof String
                ? (String) body.get("nickname") : null;
        boolean contactProvided = body != null && body.containsKey("contact");
        String contact = body != null && body.get("contact") instanceof String
                ? (String) body.get("contact") : null;
        return idempotent(req, me, "PATCH /api/v1/me/profile",
                support.toJson(body == null ? Map.of() : body), () ->
                        support.json(support.ok(Map.of("user", auth.updateProfile(
                                me, nicknameProvided, nickname, contactProvided, contact))), HttpStatus.OK));
    }

    // 阶段三 CEM-10：本人信用查询（当前分 + 流水分页，仅本人可见）。
    @GetMapping("/me/credit")
    public ResponseEntity<String> myCredit(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        var rows = credit.listEntries(me);
        int[] pp = ApiSupport.pagination(page, pageSize);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("score", credit.currentScore(me));
        data.put("pendingCount", credit.pendingCount(me));
        data.put("entries", ApiSupport.page(rows, pp[0], pp[1]));
        return support.json(support.ok(data), HttpStatus.OK);
    }

    // ---- 活动大厅 ----

    /** 大厅与「我发布的」共用的人数列（活动别名 a），含一个占位符：Java 侧当前时间。
     *  预留数不用数据库 now()：部署库时区可能是 UTC，而邀请过期时间存的是东八区墙钟，
     *  用 now() 会把仍有效的邀请算成过期、名额显示偏多（SRS §5.1 显示可用名额须扣除预留）。 */
    private static final String COUNT_COLUMNS =
            "(SELECT COUNT(*) FROM participation p WHERE p.activity_id=a.id AND p.status='FORMAL') AS formal_count, " +
            "(SELECT COUNT(*) FROM participation p WHERE p.activity_id=a.id AND p.status='WAITING') AS waiting_count, " +
            "(SELECT COUNT(*) FROM invitation i JOIN participation p ON p.id=i.participation_id " +
            " WHERE p.activity_id=a.id AND i.status='PENDING' AND i.expires_at > ?) AS reserved_count ";

    @GetMapping("/activities")
    public ResponseEntity<String> activities(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String order,
            @RequestHeader(value = "Authorization", required = false) String h) {
        Long me = auth.userId(h);
        // 停用账号只读大厅时也不再带上本人状态，避免旧 token 在只读路径上仍被当作有效身份。
        if (me != null) {
            try {
                if (!"ACTIVE".equals(auth.me(me).get("status"))) me = null;
            } catch (Exception e) { me = null; }
        }
        // 任务 9（2026-11-10）：大厅默认不列已取消活动；/my 与 /my/organized 不动。
        String fromWhere = "FROM activity a JOIN app_user u ON u.id=a.organizer_id WHERE 1=1 AND a.status <> 'CANCELLED' " +
                // 阶段四 CEM-09：治理下架的活动不在大厅展示（/my 与 /my/organized 仍可见）。
                "AND NOT EXISTS (SELECT 1 FROM activity_delist d WHERE d.activity_id=a.id AND d.delisted=1) ";
        List<Object> args = new ArrayList<>();
        // A5 序号6：q 按字面匹配；用非反斜线 ESCAPE 字符，先转义 escape 本身再转义 % 和 _，
        // PG/MySQL 语义一致，反斜线保持字面（非默认 escape 时两个库都不再特殊解释）。
        if (q != null && !q.isBlank()) {
            String literal = q.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
            fromWhere += "AND a.title LIKE ? ESCAPE '!' ";
            args.add("%" + literal + "%");
        }
        // A5 序号7：category 仅接受封闭集；空或「全部」不筛，其余 400 + fieldErrors.category。
        if (category != null && !category.isBlank() && !"全部".equals(category)) {
            if (!Set.of("羽毛球", "桌游", "学习组", "其他").contains(category))
                throw new ValidationException("category", "类别不合法");
            fromWhere += "AND a.category = ? "; args.add(category);
        }
        if (order != null && !order.isBlank() && !"preview".equals(order))
            throw new ValidationException("order", "排序方式不合法");
        int[] pp = ApiSupport.pagination(page, pageSize);
        long offset = (long) (pp[0] - 1) * pp[1];
        Object[] filterArgs = args.toArray();
        long total = jdbc.queryForObject("SELECT COUNT(*) " + fromWhere, Long.class, filterArgs);
        // 匿名预览（order=preview）：未结束活动优先、已结束靠后，组内仍按开始时间/编号升序；
        // 默认大厅保持 DEF-002 全局开始时间顺序不变。
        String orderBy = "preview".equals(order)
                ? "ORDER BY CASE WHEN a.status='ENDED' OR a.end_time <= ? THEN 1 ELSE 0 END, a.start_time, a.id "
                : "ORDER BY a.start_time, a.id ";
        String sql = "SELECT a.*, u.nickname AS organizer_name, " + COUNT_COLUMNS +
                fromWhere + orderBy + "LIMIT " + pp[1] + " OFFSET " + offset;
        List<Object> listArgs = new ArrayList<>(List.of(Timestamp.valueOf(LocalDateTime.now())));
        listArgs.addAll(args);
        if ("preview".equals(order)) listArgs.add(Timestamp.valueOf(LocalDateTime.now()));
        var rows = jdbc.queryForList(sql, listArgs.toArray());
        if (me != null && !rows.isEmpty()) {
            List<Object> statusArgs = new ArrayList<>(rows.size() + 1);
            statusArgs.add(me);
            for (var row : rows) {
                statusArgs.add(longOf(row.get("id")));
            }
            String placeholders = String.join(",", Collections.nCopies(rows.size(), "?"));
            Map<Long, Object> myStatuses = new HashMap<>();
            for (var mine : jdbc.queryForList(
                    "SELECT activity_id, status FROM participation WHERE user_id=? AND activity_id IN (" + placeholders + ")",
                    statusArgs.toArray())) {
                myStatuses.put(longOf(mine.get("activity_id")), mine.get("status"));
            }
            for (var row : rows) {
                row.put("my_status", myStatuses.getOrDefault(longOf(row.get("id")), null));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", rows);
        data.put("page", pp[0]);
        data.put("pageSize", pp[1]);
        data.put("size", pp[1]);
        data.put("total", total);
        return support.json(support.ok(data), HttpStatus.OK);
    }

    @GetMapping("/activities/{id}")
    public ResponseEntity<String> activityDetail(@PathVariable long id,
            @RequestParam(required = false) Integer rosterPage,
            @RequestParam(required = false) Integer rosterPageSize,
            @RequestParam(name = "rosterConfirmedPage", required = false) Integer rosterConfirmedPage,
            @RequestParam(name = "rosterConfirmedPageSize", required = false) Integer rosterConfirmedPageSize,
            @RequestParam(name = "rosterPendingPage", required = false) Integer rosterPendingPage,
            @RequestParam(name = "rosterPendingPageSize", required = false) Integer rosterPendingPageSize,
            @RequestParam(name = "rosterWaitingPage", required = false) Integer rosterWaitingPage,
            @RequestParam(name = "rosterWaitingPageSize", required = false) Integer rosterWaitingPageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        Long me = auth.userId(h);
        // A12 序号8：令牌解析出 userId 后核对账号状态；非 ACTIVE 或账号不存在按访客处理，
        // 不返回本人状态 / 名单；无 token 的公开详情不受影响。
        if (me != null) {
            try {
                if (!"ACTIVE".equals(auth.me(me).get("status"))) me = null;
            } catch (Exception e) { me = null; }
        }
        Map<String, Object> out = buddy.activityDetail(id, me, rosterConfirmedPage, rosterConfirmedPageSize,
                rosterPendingPage, rosterPendingPageSize, rosterWaitingPage, rosterWaitingPageSize);
        // 阶段四 CEM-09：下架活动仅组织者与管理员可见；其余人按不存在处理。
        boolean delisted = governance.isDelisted(id);
        out.put("delisted", delisted);
        if (delisted) {
            Long organizerId = longOf(out.get("organizer_id"));
            boolean isOrganizer = me != null && organizerId != null && me.longValue() == organizerId;
            if (me == null || (!isOrganizer && !governance.isAdmin(me)))
                throw new IllegalStateException("活动已下架");
        }
        // 组织者名单单独分页（rosterPage/rosterPageSize，默认 1/10），其余字段不变。
        Object roster = out.get("roster");
        if (roster instanceof List<?> list) {
            int[] pp = ApiSupport.pagination(rosterPage, rosterPageSize);
            out.put("roster", ApiSupport.page(list, pp[0], pp[1]));
        }
        // 阶段二 CEM-08：评价汇总所有人可见；本人签到 / 出勤 / 评价仅登录时返回。
        out.put("evaluation_summary", attendance.evaluationSummary(id));
        if (me != null) {
            out.put("my_checkin", attendance.myCheckin(id, me));
            out.put("my_attendance", attendance.myAttendance(id, me));
            out.put("my_evaluation", attendance.myEvaluation(id, me));
        }
        return support.json(support.ok(out), HttpStatus.OK);
    }

    // ---- 阶段二 CEM-08：签到 / 出勤 / 评价 ----

    @GetMapping("/activities/{id}/checkin-code")
    public ResponseEntity<String> checkinCode(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(attendance.checkinCode(id, me)), HttpStatus.OK);
    }

    @PostMapping("/activities/{id}/checkins")
    public ResponseEntity<String> checkin(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/activities/{id}/checkins", bodyJson, () -> {
            String code = null;
            if (body != null) {
                Object raw = body.get("code");
                if (raw instanceof String s) code = s;
                else if (raw instanceof Number n) code = String.valueOf(n);
            }
            return support.json(support.ok(attendance.checkin(id, me, code)), HttpStatus.OK);
        });
    }

    @GetMapping("/activities/{id}/attendance")
    public ResponseEntity<String> listAttendance(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(attendance.listAttendance(id, me)), HttpStatus.OK);
    }

    @PutMapping("/activities/{id}/attendance/{userId}")
    public ResponseEntity<String> verifyAttendance(@PathVariable long id, @PathVariable long userId,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String result = body != null && body.get("result") instanceof String rs ? rs : null;
        String evidence = body != null && body.get("evidence") instanceof String ev ? ev : null;
        Long versionValue = null;
        if (body != null && body.get("version") instanceof Number n) versionValue = n.longValue();
        // lambda 捕获要求 effectively final，先固定下来。
        final Long version = versionValue;
        return idempotent(req, me, "PUT /api/v1/activities/{id}/attendance/{userId}",
                support.toJson(body == null ? Map.of() : body), () -> support.json(
                        support.ok(attendance.verify(id, me, userId, result, evidence, version)),
                        HttpStatus.OK));
    }

    @PostMapping("/activities/{id}/evaluations")
    public ResponseEntity<String> createEvaluation(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        Integer ratingValue = null;
        if (body != null) {
            Object raw = body.get("rating");
            if (raw instanceof Number n) ratingValue = n.intValue();
            else if (raw instanceof String s) {
                try { ratingValue = Integer.parseInt(s.trim()); } catch (NumberFormatException ignored) { }
            }
        }
        String content = body != null && body.get("content") instanceof String cs ? cs : null;
        // lambda 捕获要求 effectively final，先固定下来。
        final Integer rating = ratingValue;
        return idempotent(req, me, "POST /api/v1/activities/{id}/evaluations",
                support.toJson(body == null ? Map.of() : body),
                () -> support.json(support.ok(attendance.upsertEvaluation(id, me, rating, content)),
                        HttpStatus.OK));
    }

    @GetMapping("/activities/{id}/evaluations")
    public ResponseEntity<String> evaluations(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(attendance.listEvaluations(id, me)), HttpStatus.OK);
    }

    @PostMapping("/activities")
    public ResponseEntity<String> create(@RequestBody Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/activities", support.toJson(body), () -> {
            // 旧代码对空标题、缺地点、非法类别、缺容量一律不校验，
            // 走到数据库约束或空指针时直接返回 500；且用 SELECT MAX(id) 取新活动 id，
            // 并发创建时多个请求会拿到同一个（别人的）id。全部在此处校验 + 用
            // 可移植的 RETURN_GENERATED_KEYS 取新活动 id（PostgreSQL 与 MySQL 驱动都支持）。
            // 阶段一：字段明确的校验错误汇总进 fieldErrors，统一 VALIDATION + 400。
            Map<String, String> errors = new LinkedHashMap<>();
            String title = body.get("title") instanceof String ? (String) body.get("title") : null;
            if (title == null || title.isBlank() || title.codePointCount(0, title.length()) > 50)
                errors.put("title", "标题需为 1-50 字");
            String location = body.get("location") instanceof String ? (String) body.get("location") : null;
            if (location == null || location.isBlank() || location.codePointCount(0, location.length()) > 100)
                errors.put("location", "地点需为 1-100 字");
            Integer capacity = null;
            Object capRaw = body.get("capacity");
            if (capRaw instanceof Number n) {
                // A6 序号10：只接受严格整数；小数与超出 int 范围一律 400，禁止 intValue() 截断。
                try {
                    java.math.BigDecimal decimal = new java.math.BigDecimal(n.toString());
                    if (decimal.stripTrailingZeros().scale() <= 0)
                        capacity = decimal.intValueExact();
                } catch (ArithmeticException | NumberFormatException ignored) { capacity = null; }
            } else if (capRaw instanceof String) {
                // 字符串仍按原口径解析；Integer.parseInt 本身拒绝小数与越界值。
                try { capacity = Integer.parseInt(((String) capRaw).trim()); } catch (NumberFormatException ignored) { }
            }
            if (capacity == null || capacity < 1 || capacity > 100)
                errors.put("capacity", "人数上限需为 1-100");
            // 2026-11-18 批次1 F4/F5：显式传 null 或非字符串不能被静默回落成「其他」/空串，
            // 否则类型错误的请求也会成功建活动（探针 P1-B1-CREATE-23/27/28/29 实测 200）。
            // 完全省略 category 时仍按原口径默认「其他」；description/conditions 缺省或 null 视为空。
            Object categoryRaw = body.get("category");
            String category;
            if (!body.containsKey("category")) category = "其他";
            else category = categoryRaw instanceof String ? (String) categoryRaw : null;
            if (category == null || !Set.of("羽毛球", "桌游", "学习组", "其他").contains(category))
                errors.put("category", "类别不合法");
            Object descriptionRaw = body.get("description");
            String description = descriptionRaw == null ? ""
                    : (descriptionRaw instanceof String ? (String) descriptionRaw : null);
            if (description == null) errors.put("description", "介绍格式不正确");
            Object conditionsRaw = body.get("conditions");
            String conditions = conditionsRaw == null ? ""
                    : (conditionsRaw instanceof String ? (String) conditionsRaw : null);
            if (conditions == null) errors.put("conditions", "参与条件格式不正确");
            if (description != null && description.codePointCount(0, description.length()) > 2000)
                errors.put("description", "介绍不能超过 2000 字");
            if (conditions != null && conditions.codePointCount(0, conditions.length()) > 500)
                errors.put("conditions", "参与条件不能超过 500 字");
            // 2026-11-17：可选封面（cover_url / coverUrl），非法时并入 fieldErrors；
            // 空串 / null / 缺失表示不设封面，落库为 NULL。
            String coverUrl = null;
            try {
                coverUrl = validateCoverUrl(coverUrlOf(body));
            } catch (ValidationException ve) {
                errors.putAll(ve.fieldErrors());
            }
            LocalDateTime deadline = null, start = null, end = null;
            try {
                // 前端 datetime-local 发来东八区墙钟，库里直接存东八区墙钟，
                // 不做任何时区转换（2026-11-06 时区统一改造，旧 shanghaiToUtcWall 已删除）。
                deadline = LocalDateTime.parse((String) body.get("deadline"));
            } catch (Exception e) { errors.put("deadline", "时间格式不正确"); }
            try { start = LocalDateTime.parse((String) body.get("start_time")); }
            catch (Exception e) { errors.put("start_time", "时间格式不正确"); }
            try { end = LocalDateTime.parse((String) body.get("end_time")); }
            catch (Exception e) { errors.put("end_time", "时间格式不正确"); }
            if (deadline != null && start != null && end != null
                    && !(LocalDateTime.now().isBefore(deadline) && !deadline.isAfter(start) && start.isBefore(end)))
                errors.put("start_time", "时间需满足：现在 < 报名截止 ≤ 开始 < 结束");
            if (!errors.isEmpty())
                throw new ValidationException(errors, errors.values().iterator().next());
            // lambda 内只能捕获 final / effectively-final 变量，先复制一份。
            // 取新活动 id 必须用列名数组 new String[]{"id"} 而不是 Statement.RETURN_GENERATED_KEYS：
            // PostgreSQL 驱动后者会把整行都当作生成键返回，getKey() 会因多键报错。
            final int capFinal = capacity;
            final LocalDateTime deadlineFinal = deadline, startFinal = start, endFinal = end;
            final String coverFinal = coverUrl;
            KeyHolder keyHolder = new GeneratedKeyHolder();
            jdbc.update(con -> {
                PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO activity(organizer_id, title, category, description, conditions, location, capacity, deadline, start_time, end_time, cover_url) " +
                        "VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                        new String[]{"id"});
                ps.setLong(1, me);
                ps.setString(2, title);
                ps.setString(3, category);
                ps.setString(4, description);
                ps.setString(5, conditions);
                ps.setString(6, location);
                ps.setInt(7, capFinal);
                ps.setTimestamp(8, Timestamp.valueOf(deadlineFinal));
                ps.setTimestamp(9, Timestamp.valueOf(startFinal));
                ps.setTimestamp(10, Timestamp.valueOf(endFinal));
                ps.setString(11, coverFinal);
                return ps;
            }, keyHolder);
            Long id = keyHolder.getKey().longValue();
            // DG-BE-06：创建也落一条整活动级变更日志（field 为空）。
            jdbc.update("INSERT INTO activity_change_log(activity_id, actor_id, change_type, field, old_value, new_value, reason, created_at) " +
                    "VALUES (?,?, 'CREATE', NULL, NULL, NULL, NULL, ?)", id, me, Timestamp.valueOf(LocalDateTime.now()));
            // A6 序号10：加法返回 activity_version（新行 updated_at），渲染口径与
            // BuddyService.versionOf 一致；旧字段 id 保留。
            Object updatedAt = jdbc.queryForObject(
                    "SELECT updated_at FROM activity WHERE id=?", Object.class, id);
            return support.json(support.ok(Map.of("id", id,
                    "activity_version", versionOf(updatedAt))), HttpStatus.OK);
        });
    }

    /** A6：版本令牌渲染，逐类型归一与 BuddyService.versionOf/asLocalDateTime 相同。 */
    private static String versionOf(Object updatedAt) {
        if (updatedAt instanceof LocalDateTime ldt) return ldt.toString();
        if (updatedAt instanceof Timestamp ts) return ts.toLocalDateTime().toString();
        if (updatedAt instanceof java.util.Date d)
            return new Timestamp(d.getTime()).toLocalDateTime().toString();
        throw new IllegalStateException("无法识别的时间类型: " + updatedAt);
    }

    @PostMapping("/activities/{id}/cancel")
    public ResponseEntity<String> cancel(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        // 任务 1（2026-11-09）：取消逻辑与取消通知都在 BuddyService.cancelActivity
        // 内完成（SDD §6.8：取消通知所有受影响成员）；二次取消幂等，不重发通知。
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        String reason = Objects.toString(body == null ? null : body.get("reason"), null);
        Boolean confirmed = nullableBool(body, "confirmed");
        return idempotent(req, me, "POST /api/v1/activities/{id}/cancel", bodyJson,
                () -> support.json(support.ok(buddy.cancelActivity(id, me, reason, confirmed)), HttpStatus.OK));
    }

    // 任务 2（2026-11-09）：组织者报名截止前改活动时间（开始 / 结束 / 截止三项）。
    // 只改时间，不扩容量与活动信息；R5 校验（截止前、时间顺序、待确认邀请保护）
    // 与变更通知都在 BuddyService.reschedule 内。前端入口由苏晴在详情页组织者视角加。
    @PostMapping("/activities/{id}/reschedule")
    public ResponseEntity<String> reschedule(@PathVariable long id,
            @RequestBody Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/activities/{id}/reschedule", support.toJson(body), () -> {
            LocalDateTime deadline, start, end;
            try {
                deadline = LocalDateTime.parse((String) body.get("deadline"));
                start = LocalDateTime.parse((String) body.get("start_time"));
                end = LocalDateTime.parse((String) body.get("end_time"));
            } catch (Exception e) {
                throw new IllegalStateException("时间格式不正确");
            }
            return support.json(support.ok(buddy.reschedule(id, me, deadline, start, end)), HttpStatus.OK);
        });
    }

    @PatchMapping("/activities/{id}/edit")
    public ResponseEntity<String> patchActivityEdit(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        return editActivity(id, body, h, req, "PATCH /api/v1/activities/{id}/edit");
    }

    @PostMapping("/activities/{id}/edit")
    public ResponseEntity<String> postActivityEdit(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        return editActivity(id, body, h, req, "POST /api/v1/activities/{id}/edit");
    }

    private ResponseEntity<String> editActivity(long id, Map<String, Object> body, String h,
                                                HttpServletRequest req, String endpointKey) {
        long me = require(h);
        // 幂等摘要包含随后单独传给服务的 expectedVersion。
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        Map<String, Object> fields = new LinkedHashMap<>(body == null ? Map.of() : body);
        String expectedVersion = Objects.toString(fields.remove("expectedVersion"), null);
        return idempotent(req, me, endpointKey, bodyJson,
                () -> support.json(support.ok(buddy.editActivity(me, id, fields, expectedVersion)), HttpStatus.OK));
    }

    // 2026-11-17：组织者改封面 / 清除回默认。body.cover_url（兼容 coverUrl）为空串
    // 或 null 表示清除。与 reschedule 同一组织者口径；写接口走幂等包装。
    @PutMapping("/activities/{id}/cover")
    public ResponseEntity<String> updateCover(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "PUT /api/v1/activities/{id}/cover", bodyJson, () -> {
            var act = jdbc.queryForMap("SELECT organizer_id, cover_url FROM activity WHERE id=?", id);
            long organizerId = ((Number) act.get("organizer_id")).longValue();
            if (organizerId != me)
                throw new IllegalStateException("只有组织者可以修改封面");
            String coverUrl = validateCoverUrl(coverUrlOf(body));
            jdbc.update("UPDATE activity SET cover_url=?, updated_at=? WHERE id=?",
                    coverUrl, Timestamp.valueOf(LocalDateTime.now()), id);
            jdbc.update("INSERT INTO activity_change_log(activity_id, actor_id, change_type, field, old_value, new_value, reason, created_at) " +
                    "VALUES (?,?, 'COVER', 'cover_url', ?, ?, NULL, ?)",
                    id, me, act.get("cover_url"), coverUrl, Timestamp.valueOf(LocalDateTime.now()));
            // Map.of 不接受 null value，清除时 cover_url 为 null，改用 LinkedHashMap。
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("id", id);
            data.put("cover_url", coverUrl);
            return support.json(support.ok(data), HttpStatus.OK);
        });
    }

    // DG-BE-06：活动变更日志（组织者本人 + 管理员可见，服务层校验并抛 403；分页口径同其他列表）。
    @GetMapping("/activities/{id}/changes")
    public ResponseEntity<String> activityChanges(@PathVariable long id,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        var rows = buddy.listActivityChanges(id, me, governance.isAdmin(me));
        int[] pp = ApiSupport.pagination(page, pageSize);
        return support.json(support.ok(ApiSupport.page(rows, pp[0], pp[1])), HttpStatus.OK);
    }

    // 任务 9（2026-11-09）：站内留言——详情页「给组织者留言」，登录用户报名前后均可。
    @PostMapping("/activities/{id}/messages")
    public ResponseEntity<String> postMessage(@PathVariable long id,
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/activities/{id}/messages", support.toJson(body),
                () -> support.json(support.ok(buddy.postMessage(id, me, body.get("content"))), HttpStatus.OK));
    }

    // 任务 17（2026-11-10）：留言查询接口——组织者看全部留言，本人只看自己发过的
    // （各附组织者回复）；他人留言不可见。详情页「我发过的留言」区用此接口。
    @GetMapping("/activities/{id}/messages")
    public ResponseEntity<String> messages(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        var act = jdbc.queryForMap("SELECT organizer_id FROM activity WHERE id=?", id);
        var list = Objects.equals(((Number) act.get("organizer_id")).longValue(), me)
                ? buddy.listMessages(id)
                : buddy.listMyMessages(id, me);
        return support.json(support.ok(list), HttpStatus.OK);
    }

    // 任务 9：组织者在名单视图回一条（每条留言只能回一条，回复走站内通知给留言人）。
    @PostMapping("/activities/{id}/messages/{mid}/reply")
    public ResponseEntity<String> replyMessage(@PathVariable long id, @PathVariable long mid,
            @RequestBody Map<String, String> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/activities/{id}/messages/{mid}/reply", support.toJson(body),
                () -> support.json(support.ok(buddy.replyMessage(id, me, mid, body.get("content"))), HttpStatus.OK));
    }

    // 阶段一 B-CEM-03：组织者有据移出成员。
    @PostMapping("/activities/{id}/members/{userId}/remove")
    public ResponseEntity<String> removeMember(@PathVariable long id, @PathVariable long userId,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String reason = body != null && body.get("reason") instanceof String
                ? (String) body.get("reason") : null;
        return idempotent(req, me, "POST /api/v1/activities/{id}/members/{userId}/remove",
                support.toJson(body == null ? Map.of() : body), () -> support.json(
                        support.ok(buddy.removeMember(id, me, userId, reason)), HttpStatus.OK));
    }

    // ---- 报名 / 退出 / 放弃候补 / 递补 ----

    @PostMapping("/activities/{id}/signup")
    public ResponseEntity<String> signup(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        boolean confirm = flag(body, "confirmConflict");
        boolean conditionsConfirmed = flag(body, "conditions_confirmed");
        String conflictToken = body != null && body.get("conflictToken") instanceof String token ? token : null;
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/activities/{id}/signup", bodyJson, () -> {
            // 阶段四 CEM-09：下架活动不可报名（大厅已隐藏，直连详情页也拦住）。
            if (governance.isDelisted(id)) throw new IllegalStateException("活动已下架，无法报名");
            return support.json(support.ok(buddy.signup(id, me, confirm, conditionsConfirmed, conflictToken)), HttpStatus.OK);
        });
    }

    @PostMapping("/participations/{id}/withdraw")
    public ResponseEntity<String> withdraw(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        Boolean confirmed = nullableBool(body, "confirmed");
        String version = Objects.toString(body == null ? null : body.get("version"), null);
        return idempotent(req, me, "POST /api/v1/participations/{id}/withdraw", bodyJson,
                () -> support.json(support.ok(buddy.withdraw(id, me, confirmed, version)), HttpStatus.OK));
    }

    // 阶段一 A7：放弃候补（与正式退出分开）。
    @PostMapping("/participations/{id}/abandon")
    public ResponseEntity<String> abandon(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        Boolean confirmed = nullableBool(body, "confirmed");
        String version = Objects.toString(body == null ? null : body.get("version"), null);
        return idempotent(req, me, "POST /api/v1/participations/{id}/abandon", bodyJson,
                () -> support.json(support.ok(buddy.abandon(id, me, confirmed, version)), HttpStatus.OK));
    }

    // 阶段一 A1：参与事件流，仅参与本人可见。
    @GetMapping("/participations/{id}/events")
    public ResponseEntity<String> events(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(buddy.listEvents(id, me)), HttpStatus.OK);
    }

    @PostMapping("/invitations/{id}/accept")
    public ResponseEntity<String> accept(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        boolean confirm = flag(body, "confirmConflict");
        String conflictToken = body != null && body.get("conflictToken") instanceof String token ? token : null;
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/invitations/{id}/accept", bodyJson, () -> {
            var result = buddy.respondInvitation(id, me, true, confirm, conflictToken);
            return respondResult(result);
        });
    }

    @PostMapping("/invitations/{id}/reject")
    public ResponseEntity<String> reject(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/invitations/{id}/reject", "{}", () -> {
            var result = buddy.respondInvitation(id, me, false, false);
            return respondResult(result);
        });
    }

    private ResponseEntity<String> respondResult(Map<String, Object> result) {
        if (!Boolean.TRUE.equals(result.get("_respond_error"))) {
            return support.json(support.ok(result), HttpStatus.OK);
        }
        Map<String, Object> state = new LinkedHashMap<>(result);
        state.remove("code");
        state.remove("message");
        state.keySet().removeIf(key -> key != null && key.startsWith("_"));
        String code = Objects.toString(result.get("code"), "");
        String message = Objects.toString(result.get("message"), "");
        return support.json(support.error(code.isBlank() ? "ERROR" : code,
                message.isBlank() ? "邀请已失效" : message, state), HttpStatus.BAD_REQUEST);
    }

    // ---- 我的活动 / 通知 ----

    @GetMapping("/my")
    public ResponseEntity<String> my(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Integer size,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        LocalDateTime now = LocalDateTime.now();
        var rows = jdbc.queryForList(
                "SELECT p.*, a.title, a.location, a.capacity, a.start_time, a.deadline, " +
                "a.end_time, a.status AS activity_status, " +
                // 阶段四 CEM-09：下架活动仍在“我的活动”中展示，附带标记供前端提示。
                "(SELECT COALESCE(d.delisted,0) FROM activity_delist d WHERE d.activity_id=a.id) AS delisted, " +
                "(SELECT i.id FROM invitation i WHERE i.participation_id=p.id AND i.status='PENDING' ORDER BY i.id DESC LIMIT 1) AS invitation_id, " +
                "(SELECT i.expires_at FROM invitation i WHERE i.participation_id=p.id AND i.status='PENDING' ORDER BY i.id DESC LIMIT 1) AS invitation_expires_at " +
                "FROM participation p JOIN activity a ON a.id=p.activity_id WHERE p.user_id=? " +
                "ORDER BY p.updated_at DESC, p.id DESC", me);
        String filter = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (Set.of("FORMAL", "WAITING", "HISTORY").contains(filter)) {
            rows = rows.stream().filter(row -> {
                Object status = row.get("status");
                boolean formal = "FORMAL".equals(status);
                boolean ended = "ENDED".equals(row.get("activity_status"));
                boolean waitlisted = "WAITING".equals(status) || "INVITED".equals(status);
                LocalDateTime deadline = toLdt(row.get("deadline"));
                return switch (filter) {
                    case "FORMAL" -> formal && !ended;
                    case "WAITING" -> waitlisted && deadline != null && now.isBefore(deadline);
                    case "HISTORY" -> "WITHDRAWN".equals(status) || "EXPIRED".equals(status)
                            || "CANCELLED".equals(status) || (formal && ended)
                            || (waitlisted && deadline != null && !now.isBefore(deadline));
                    default -> true;
                };
            }).toList();
        }
        int[] pp = ApiSupport.pagination(page, size != null ? size : pageSize);
        Map<String, Object> data = ApiSupport.page(rows, pp[0], pp[1]);
        // ApiSupport.page 切片保留 JdbcTemplate 返回的行 Map，仅补充本页行。
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) data.get("items");
        for (var row : items) {
            Object status = row.get("status");
            LocalDateTime deadline = toLdt(row.get("deadline"));
            boolean beforeDeadline = deadline != null && now.isBefore(deadline);
            if ("WAITING".equals(status)) {
                if (beforeDeadline) {
                    var queue = jdbc.queryForList(
                            "SELECT id FROM participation WHERE activity_id=? AND status='WAITING' ORDER BY queued_at, id",
                            row.get("activity_id"));
                    Long participationId = longOf(row.get("id"));
                    for (int i = 0; i < queue.size(); i++) {
                        if (participationId != null && participationId.equals(longOf(queue.get(i).get("id")))) {
                            row.put("my_rank", i + 1);
                            break;
                        }
                    }
                } else if (deadline != null) {
                    row.put("my_rank", null);
                    row.put("result_note", "报名已截止，未获得名额");
                }
            } else if ("INVITED".equals(status)) {
                LocalDateTime expiresAt = toLdt(row.get("invitation_expires_at"));
                if (!beforeDeadline || row.get("invitation_id") == null || expiresAt == null
                        || !expiresAt.isAfter(now)) {
                    row.put("invitation_id", null);
                    row.put("invitation_expires_at", null);
                }
            } else if ("EXPIRED".equals(status)) {
                var details = jdbc.queryForList(
                        "SELECT CASE WHEN event_type='INVITE_EXPIRED' THEN '邀请过期，未获得名额' " +
                                "ELSE detail END FROM participation_events " +
                                "WHERE participation_id=? AND to_status='EXPIRED' " +
                                "AND event_type IN ('SIGNUP_CLOSED','INVITE_EXPIRED') " +
                                "ORDER BY id DESC LIMIT 1",
                        String.class, row.get("id"));
                String detail = details.isEmpty() ? null : details.get(0);
                row.put("result_note", detail == null || detail.isBlank()
                        ? "报名已截止，未获得名额" : detail);
            }
        }
        return support.json(support.ok(data), HttpStatus.OK);
    }

    private static LocalDateTime toLdt(Object value) {
        if (value instanceof LocalDateTime ldt) return ldt;
        if (value instanceof Timestamp ts) return ts.toLocalDateTime();
        if (value instanceof java.util.Date d) return new Timestamp(d.getTime()).toLocalDateTime();
        return null;
    }

    // 任务 2：我组织的活动（带正式/候补/预留人数）。新接口，不改 /api/my 的返回形状
    // （测试与前端都按列表使用它），苏晴在前端另调此接口渲染「我组织的」一栏。
    @GetMapping("/my/organized")
    public ResponseEntity<String> myOrganized(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        var rows = jdbc.queryForList(
                "SELECT a.*, " +
                // 阶段四 CEM-09：同 /my，下架活动保留展示并附带标记。
                "(SELECT COALESCE(d.delisted,0) FROM activity_delist d WHERE d.activity_id=a.id) AS delisted, " +
                COUNT_COLUMNS +
                "FROM activity a WHERE a.organizer_id=? ORDER BY a.start_time, a.id",
                Timestamp.valueOf(LocalDateTime.now()), me);
        int[] pp = ApiSupport.pagination(page, pageSize);
        return support.json(support.ok(ApiSupport.page(rows, pp[0], pp[1])), HttpStatus.OK);
    }

    @GetMapping("/notifications")
    public ResponseEntity<String> notifications(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String unread,
            @RequestParam(required = false) String type,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        String unreadFilter = unread == null ? "" : unread.trim();
        boolean unreadOnly = "1".equals(unreadFilter) || "true".equalsIgnoreCase(unreadFilter);
        Set<String> allowedTypes = Set.of("报名", "候补", "邀请", "变更", "退出", "取消", "留言");
        List<String> types = type == null ? List.of() : Arrays.stream(type.split(","))
                .map(String::trim).filter(allowedTypes::contains).distinct().toList();
        // 任务 4 配合（2026-11-10）：邀请通知附加 expires_at（LEFT JOIN invitation），
        // 前端倒计时优先用该字段，解析通知文案为兜底；非邀请类通知该字段为 null。
        // 阶段一：只返回已发布通知（outbox），data 额外保留 unread 字段。
        int[] pp = ApiSupport.pagination(page, pageSize);
        Map<String, Object> data = buddy.listNotifications(me, pp[0], pp[1], unreadOnly, types);
        return support.json(support.ok(data), HttpStatus.OK);
    }

    @PostMapping("/notifications/{id}/read")
    public ResponseEntity<String> readNotification(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/notifications/{id}/read", "{}",
                () -> support.json(support.ok(buddy.readNotification(me, id)), HttpStatus.OK));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<String> readAll(@RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "POST /api/v1/notifications/read-all", "{}", () -> {
            jdbc.update("UPDATE notification SET read_at=? " +
                            "WHERE user_id=? AND read_at IS NULL AND status='PUBLISHED'",
                    Timestamp.valueOf(LocalDateTime.now()), me);
            return support.json(support.ok(Map.of()), HttpStatus.OK);
        });
    }

    /** 通知可删除（2026-12-12）：删本人已发布通知（软删）；他人/不存在统一 400「通知不存在」。 */
    @DeleteMapping("/notifications/{id}")
    public ResponseEntity<String> deleteNotification(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        // 请求哈希带 id：同幂等键删不同通知判冲突，不静默回放首条结果。
        return idempotent(req, me, "DELETE /api/v1/notifications/{id}", "{\"id\":" + id + "}",
                () -> support.json(support.ok(buddy.deleteNotification(me, id)), HttpStatus.OK));
    }

    /** 批量清空：只清本人已读通知，不误删未读。 */
    @DeleteMapping("/notifications")
    public ResponseEntity<String> clearReadNotifications(
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        return idempotent(req, me, "DELETE /api/v1/notifications", "{}",
                () -> support.json(support.ok(buddy.clearReadNotifications(me)), HttpStatus.OK));
    }

    // ---- 阶段四 CEM-09：用户侧治理（举报 / 申诉 / 账号找回） ----

    @PostMapping("/complaints")
    public ResponseEntity<String> fileComplaint(@RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/complaints", bodyJson, () ->
                support.json(support.ok(strIds(governance.fileComplaint(me,
                        num(body, "activity_id"), num(body, "subject_user_id"),
                        str(body, "category"), str(body, "reason"), evidenceIdsOf(body)), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/complaints/mine")
    public ResponseEntity<String> myComplaints(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(pageGovernance(
                governance.listComplaints(me, null, 500), page, pageSize)), HttpStatus.OK);
    }

    @PutMapping("/complaints/{id}")
    public ResponseEntity<String> supplementComplaint(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "PUT /api/v1/complaints/{id}", bodyJson, () ->
                support.json(support.ok(strIds(governance.supplementComplaint(me, id,
                        evidenceIdsOf(body)), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/complaints/{id}")
    public ResponseEntity<String> complaintDetail(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        Map<String, Object> row = governance.getComplaint(id);
        if (row == null) throw new IllegalStateException("记录不存在");
        Long applicantId = longOf(row.get("applicant_id"));
        // 仅举报人本人或管理员可见；他人一律按不存在处理，不泄露记录存在性。
        if (applicantId == null || (applicantId != me
                && (!governance.isAdmin(me) || governance.isBanned(me))))
            throw new IllegalStateException("记录不存在");
        return support.json(support.ok(strIds(row, GOVERNANCE_ID_KEYS)), HttpStatus.OK);
    }

    @PostMapping("/appeals")
    public ResponseEntity<String> fileAppeal(@RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = require(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/appeals", bodyJson, () ->
                support.json(support.ok(strIds(governance.fileAppeal(me,
                        num(body, "attendance_id"), num(body, "decision_id"),
                        num(body, "complaint_id"), str(body, "reason"), evidenceIdsOf(body)), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/appeals/mine")
    public ResponseEntity<String> myAppeals(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        return support.json(support.ok(pageGovernance(
                governance.listAppeals(me, null, 500), page, pageSize)), HttpStatus.OK);
    }

    @GetMapping("/appeals/{id}")
    public ResponseEntity<String> appealDetail(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = require(h);
        Map<String, Object> row = governance.getAppeal(id);
        if (row == null) throw new IllegalStateException("记录不存在");
        Long applicantId = longOf(row.get("applicant_id"));
        if (applicantId == null || (applicantId != me
                && (!governance.isAdmin(me) || governance.isBanned(me))))
            throw new IllegalStateException("记录不存在");
        return support.json(support.ok(strIds(row, GOVERNANCE_ID_KEYS)), HttpStatus.OK);
    }

    // 账号找回 / 封禁复核：未登录也可提交与查询。幂等分组 userId 传 0（带键时以 0 分组）。
    @PostMapping("/recovery")
    public ResponseEntity<String> submitRecovery(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest req) {
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, 0L, "POST /api/v1/recovery", bodyJson, () ->
                support.json(support.ok(strIds(governance.submitRecovery(
                        str(body, "account"), intVal(body, "request_type"),
                        str(body, "reason"), str(body, "contact"), evidenceIdsOf(body)), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/recovery/{id}")
    public ResponseEntity<String> recoveryStatus(@PathVariable long id,
            @RequestParam(value = "query_token", required = false) String queryToken) {
        return support.json(support.ok(strIds(
                governance.recoveryStatus(id, queryToken), GOVERNANCE_ID_KEYS)), HttpStatus.OK);
    }

    @PostMapping("/recovery/reset")
    public ResponseEntity<String> recoveryReset(@RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest req) {
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, 0L, "POST /api/v1/recovery/reset", bodyJson, () ->
                support.json(support.ok(governance.resetPasswordWithCredential(
                        str(body, "credential"), str(body, "new_password"))), HttpStatus.OK));
    }

    // ---- 阶段四 CEM-09：管理员治理工作台（全部 requireAdmin） ----

    @GetMapping("/admin/overview")
    public ResponseEntity<String> adminOverview(
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(governance.overview()), HttpStatus.OK);
    }

    @GetMapping("/admin/admins")
    public ResponseEntity<String> adminAdmins(
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(strIds(governance.listAdmins())), HttpStatus.OK);
    }

    @PostMapping("/admin/admins")
    public ResponseEntity<String> appointAdmin(@RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/admins", bodyJson, () ->
                support.json(support.ok(strIds(governance.appointAdmin(me,
                        requiredLong(body, "user_id"), str(body, "note")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @PostMapping("/admin/admins/{userId}/revoke")
    public ResponseEntity<String> revokeAdmin(@PathVariable long userId,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/admins/{userId}/revoke", bodyJson, () ->
                support.json(support.ok(strIds(governance.revokeAdmin(me, userId,
                        str(body, "reason")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/users")
    public ResponseEntity<String> adminUsers(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean banned,
            @RequestParam(value = "is_admin", required = false) Boolean isAdmin,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listUsers(q, status, banned, isAdmin, 500), page, pageSize)), HttpStatus.OK);
    }

    @GetMapping("/admin/users/{id}")
    public ResponseEntity<String> adminUserDetail(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = requireAdmin(h);
        return support.json(support.ok(governance.getUserAdmin(me, id)), HttpStatus.OK);
    }

    @GetMapping("/admin/users/{id}/ban-impact")
    public ResponseEntity<String> banImpact(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h) {
        long me = requireAdmin(h);
        return support.json(support.ok(strIds(
                governance.banImpact(me, id), GOVERNANCE_ID_KEYS)), HttpStatus.OK);
    }

    @PostMapping("/admin/users/{id}/ban")
    public ResponseEntity<String> banUser(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/users/{id}/ban", bodyJson, () ->
                support.json(support.ok(strIds(governance.banUser(me, id,
                        intVal(body, "days"), str(body, "reason"),
                        str(body, "future_formal"), str(body, "organized")),
                        GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @PostMapping("/admin/decisions/{id}/retry")
    public ResponseEntity<String> retryDecision(@PathVariable long id,
            @RequestHeader(value = "Authorization", required = false) String h, HttpServletRequest req) {
        long me = requireAdmin(h);
        return idempotent(req, me, "POST /api/v1/admin/decisions/{id}/retry", Long.toString(id), () ->
                support.json(support.ok(governance.retryDecisionExecution(me, id)), HttpStatus.OK));
    }

    @PostMapping("/admin/users/{id}/unban")
    public ResponseEntity<String> unbanUser(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/users/{id}/unban", bodyJson, () ->
                support.json(support.ok(strIds(governance.unbanUser(me, id,
                        str(body, "reason")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/bans")
    public ResponseEntity<String> adminBans(
            @RequestParam(value = "expired_only", required = false) Boolean expiredOnly,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listBans(Boolean.TRUE.equals(expiredOnly)), page, pageSize)), HttpStatus.OK);
    }

    @GetMapping("/admin/activities")
    public ResponseEntity<String> adminActivities(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean delisted,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listActivitiesAdmin(status, delisted), page, pageSize)), HttpStatus.OK);
    }

    @PostMapping("/admin/activities/{id}/delist")
    public ResponseEntity<String> delistActivity(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/activities/{id}/delist", bodyJson, () ->
                support.json(support.ok(strIds(governance.delistActivity(me, id,
                        str(body, "reason")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @PostMapping("/admin/activities/{id}/relist")
    public ResponseEntity<String> relistActivity(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/activities/{id}/relist", bodyJson, () ->
                support.json(support.ok(strIds(governance.relistActivity(me, id,
                        str(body, "reason")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/complaints")
    public ResponseEntity<String> adminComplaints(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listComplaints(null, state, 500), page, pageSize)), HttpStatus.OK);
    }

    @PostMapping("/admin/complaints/{id}/handle")
    public ResponseEntity<String> handleComplaint(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/complaints/{id}/handle", bodyJson, () ->
                support.json(support.ok(strIds(governance.handleComplaint(me, id,
                        str(body, "outcome"), str(body, "result")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/appeals")
    public ResponseEntity<String> adminAppeals(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listAppeals(null, state, 500), page, pageSize)), HttpStatus.OK);
    }

    @PostMapping("/admin/appeals/{id}/review")
    public ResponseEntity<String> reviewAppeal(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/appeals/{id}/review", bodyJson, () ->
                support.json(support.ok(strIds(governance.reviewAppeal(me, id,
                        str(body, "outcome"), str(body, "new_result"), str(body, "result")),
                        GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/recovery")
    public ResponseEntity<String> adminRecovery(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listRecovery(state, 500), page, pageSize)), HttpStatus.OK);
    }

    @PostMapping("/admin/recovery/{id}/review")
    public ResponseEntity<String> reviewRecovery(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/recovery/{id}/review", bodyJson, () ->
                support.json(support.ok(strIds(governance.reviewRecovery(me, id,
                        str(body, "outcome"), str(body, "note")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/credit-reviews")
    public ResponseEntity<String> adminCreditReviews(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listCreditReviews(state, 500), page, pageSize)), HttpStatus.OK);
    }

    @PostMapping("/admin/credit-reviews/{id}/handle")
    public ResponseEntity<String> handleCreditReview(@PathVariable long id,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/credit-reviews/{id}/handle", bodyJson, () ->
                support.json(support.ok(strIds(governance.handleCreditReview(me, id,
                        str(body, "outcome"), str(body, "note")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    @GetMapping("/admin/actions")
    public ResponseEntity<String> adminActions(@RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer pageSize,
            @RequestHeader(value = "Authorization", required = false) String h) {
        requireAdmin(h);
        return support.json(support.ok(pageGovernance(
                governance.listActions(500), page, pageSize)), HttpStatus.OK);
    }

    // DG-ADM-02：治理事项处理期限延期登记（服务层 GovernanceService.extendDeadline 已落地）。
    @PostMapping("/admin/deadline-extensions")
    public ResponseEntity<String> extendDeadline(@RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "Authorization", required = false) String h,
            HttpServletRequest req) {
        long me = requireAdmin(h);
        String bodyJson = support.toJson(body == null ? Map.of() : body);
        return idempotent(req, me, "POST /api/v1/admin/deadline-extensions", bodyJson, () ->
                support.json(support.ok(strIds(governance.extendDeadline(me,
                        str(body, "kind"), requiredLong(body, "target_id"),
                        str(body, "reason"), intVal(body, "extend_workdays")), GOVERNANCE_ID_KEYS)), HttpStatus.OK));
    }

    // ---- 演示重置（仅演示用）：清空业务数据并恢复种子 ----
    // 修复前：无需任何登录即可调用，且不清空内存会话。序列重启后新注册用户
    // 会复用旧用户的 id，旧 token 不经任何校验就能冒用新用户（已复现）。
    // 修复后：必须登录才能重置；种子写入成功后清空全部会话；删除 + 种子在同一事务内。
    @Transactional
    @PostMapping("/demo/reset")
    public ResponseEntity<String> reset(@RequestHeader(value = "Authorization", required = false) String h) {
        require(h);
        // 阶段四 CEM-09 治理新表：按 FK 依赖从子到父清空（须先于 attendance_revision /
        // activity / app_user 清空）。
        jdbc.update("DELETE FROM governance_action");
        jdbc.update("DELETE FROM appeal");
        jdbc.update("DELETE FROM complaint");
        jdbc.update("DELETE FROM recovery_request");
        jdbc.update("DELETE FROM user_ban");
        jdbc.update("DELETE FROM activity_delist");
        jdbc.update("DELETE FROM governance_decision");
        jdbc.update("DELETE FROM administrator");
        // 阶段一新表也一并清空，否则序列重置后旧事件/回执会挂到新数据上。
        // 阶段三 CEM-10 新表：引用 attendance / attendance_revision，先于其清空。
        jdbc.update("DELETE FROM credit_recalc_history");
        jdbc.update("DELETE FROM credit_review");
        jdbc.update("DELETE FROM credit_entry");
        // 阶段二 CEM-08 新表：按外键依赖从子到父清空。
        jdbc.update("DELETE FROM evaluation");
        jdbc.update("DELETE FROM attendance_revision");
        jdbc.update("DELETE FROM attendance");
        jdbc.update("DELETE FROM checkin");
        jdbc.update("DELETE FROM checkin_attempt");
        jdbc.update("DELETE FROM participation_events");
        jdbc.update("DELETE FROM activity_change_log");
        jdbc.update("DELETE FROM command_receipts");
        jdbc.update("DELETE FROM feedback");
        jdbc.update("DELETE FROM notification");
        jdbc.update("DELETE FROM invitation");
        jdbc.update("DELETE FROM participation");
        jdbc.update("DELETE FROM activity");
        jdbc.update("DELETE FROM app_user");
        // 重置自增序列，避免演示时编号无限增长
        // MySQL 没有 SEQUENCE：表已清空，AUTO_INCREMENT = 1 即从 1 开始；
        // PostgreSQL 保持原 ALTER SEQUENCE。
        if (mysql) {
            jdbc.execute("ALTER TABLE app_user AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE activity AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE participation AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE invitation AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE notification AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE participation_events AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE activity_change_log AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE command_receipts AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE evaluation AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE attendance_revision AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE attendance AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE checkin AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE checkin_attempt AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE credit_entry AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE credit_recalc_history AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE credit_review AUTO_INCREMENT = 1");
            // 阶段四 CEM-09：仅 5 张治理表有自增主键（user_ban / activity_delist /
            // administrator 的主键是外键列，无自增，不重置）。
            jdbc.execute("ALTER TABLE governance_action AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE appeal AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE complaint AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE recovery_request AUTO_INCREMENT = 1");
            jdbc.execute("ALTER TABLE governance_decision AUTO_INCREMENT = 1");
        } else {
            jdbc.execute("ALTER SEQUENCE app_user_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE activity_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE participation_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE invitation_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE notification_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE participation_events_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE activity_change_log_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE command_receipts_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE evaluation_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE attendance_revision_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE attendance_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE checkin_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE checkin_attempt_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE credit_entry_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE credit_recalc_history_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE credit_review_id_seq RESTART WITH 1");
            // 阶段四 CEM-09：5 张有 BIGSERIAL 主键的治理表。
            jdbc.execute("ALTER SEQUENCE governance_action_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE appeal_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE complaint_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE recovery_request_id_seq RESTART WITH 1");
            jdbc.execute("ALTER SEQUENCE governance_decision_id_seq RESTART WITH 1");
        }
        // 种子逻辑与 SeedRunner 相同，这里直接复用其 run()（空库时写入）
        new com.campusbuddy.service.SeedRunner(jdbc).run();
        auth.clearSessions();
        return support.json(support.ok(Map.of()), HttpStatus.OK);
    }
}
