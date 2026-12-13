#!/usr/bin/env python3
"""16-slide defense deck: 校园活动组队平台 · 系统概要设计 (CEM-SDD-0001 V1.3).
Claude REA PPT translation: cream canvas bg (center-blank), white cards,
1pt border #E8E6DC, card radius 12px=9pt via adjustment formula,
single-closed-border rule, no gradients, no shadows.
Fonts: Noto Serif SC; STXingkai only for cover/closing display (>=50pt).
All runs >= 14pt. Content source: SDD v1.3 (upload.docx) + blueprint md,
with fact-check fixes applied (CEM-10 定时任务, Argon2id 拟选,
Idempotency-Key scope, backup contents, GET qualifier).
"""
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.enum.shapes import MSO_SHAPE
from pptx.oxml.ns import qn
from PIL import Image
import os

HOME = os.path.expanduser("~")
BG = os.path.join(HOME, "workspace/campus-buddy/assets/bg-sdd-v13-20261115.jpg")
FIGS = os.path.join(HOME, "workspace/campus-buddy/sdd-v13-figs")
OUTDIR = os.path.join(HOME, "workspace/campus-buddy/sdd-v13-defense")
os.makedirs(OUTDIR, exist_ok=True)
OUT = os.path.join(OUTDIR, "校园活动组队平台-系统概要设计-答辩V1.3-新版.pptx")

INK = RGBColor(0x14, 0x14, 0x13)
CLAY = RGBColor(0xD9, 0x77, 0x57)
GREY = RGBColor(0x5E, 0x5D, 0x59)
WHITE = RGBColor(0xFF, 0xFF, 0xFF)
BORDER = RGBColor(0xE8, 0xE6, 0xDC)
CREAM = RGBColor(0xF0, 0xEF, 0xEC)

prs = Presentation()
prs.slide_width = Inches(13.333)
prs.slide_height = Inches(7.5)
BLANK = prs.slide_layouts[6]
SERIF = "Noto Serif SC"
DISPLAY = "STXingkai"
TOTAL = 16

def new_slide():
    s = prs.slides.add_slide(BLANK)
    s.shapes.add_picture(BG, 0, 0, prs.slide_width, prs.slide_height)
    return s

def tb(s, x, y, w, h, paras, align=PP_ALIGN.LEFT, space_after=8, line_spacing=1.12):
    tx = s.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tx.text_frame
    tf.word_wrap = True
    for i, runs in enumerate(paras):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.alignment = align
        p.space_after = Pt(space_after)
        p.line_spacing = line_spacing
        for (t, size, bold, color, font) in runs:
            r = p.add_run()
            r.text = t
            r.font.size = Pt(size)
            r.font.bold = bold
            r.font.color.rgb = color
            r.font.name = font
    return tx

def R(t, size=16, bold=False, color=INK, font=SERIF):
    return (t, size, bold, color, font)

def bullets(s, x, y, w, h, items, size=16, space_after=12):
    paras = []
    for lead, rest in items:
        runs = [R("▸ ", size, True, CLAY)]
        if lead:
            runs.append(R(lead, size, True))
        runs.append(R(rest, size))
        paras.append(runs)
    return tb(s, x, y, w, h, paras, space_after=space_after, line_spacing=1.15)

def card(s, x, y, w, h, radius_pt=9.0):
    shp = s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(h))
    shp.fill.solid()
    shp.fill.fore_color.rgb = WHITE
    shp.line.color.rgb = BORDER
    shp.line.width = Pt(1)
    shp.shadow.inherit = False
    try:
        shp.adjustments[0] = radius_pt / min(w * 72.0, h * 72.0)
    except Exception:
        pass
    return shp

def hairline(s, x, y, w):
    shp = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(0.014))
    shp.fill.solid(); shp.fill.fore_color.rgb = BORDER
    shp.line.fill.background(); shp.shadow.inherit = False
    return shp

def vhairline(s, x, y, h):
    shp = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(0.014), Inches(h))
    shp.fill.solid(); shp.fill.fore_color.rgb = BORDER
    shp.line.fill.background(); shp.shadow.inherit = False
    return shp

def claybar(s, x, y, w):
    shp = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(w), Inches(0.045))
    shp.fill.solid(); shp.fill.fore_color.rgb = CLAY
    shp.line.fill.background(); shp.shadow.inherit = False
    return shp

def sq(s, x, y, size=0.13):
    shp = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(x), Inches(y), Inches(size), Inches(size))
    shp.fill.solid(); shp.fill.fore_color.rgb = CLAY
    shp.line.fill.background(); shp.shadow.inherit = False
    return shp

def header(s, kicker, title):
    sq(s, 1.0, 0.50)
    tb(s, 1.25, 0.42, 11.0, 0.35, [[R(kicker, 14, True, CLAY)]])
    tb(s, 1.0, 0.78, 11.3, 0.65, [[R(title, 28, True)]])
    hairline(s, 1.0, 1.46, 11.33)
    claybar(s, 1.0, 1.435, 0.9)

def footer(s, n):
    hairline(s, 1.0, 7.04, 11.33)
    tb(s, 1.0, 7.12, 8.0, 0.32,
       [[R("校园活动组队平台 · 系统概要设计 V1.3", 14, False, GREY)]])
    tb(s, 10.33, 7.12, 2.0, 0.32,
       [[R("%d / %d" % (n, TOTAL), 14, True, CLAY)]], align=PP_ALIGN.RIGHT)

def notes(s, txt):
    s.notes_slide.placeholders[1].text = txt

def pic_w(s, path, x, y, w_in):
    iw, ih = Image.open(path).size
    h_in = w_in * ih / iw
    s.shapes.add_picture(path, Inches(x), Inches(y), width=Inches(w_in), height=Inches(h_in))
    return h_in

def pic_h(s, path, x, y, h_in):
    iw, ih = Image.open(path).size
    w_in = h_in * iw / ih
    s.shapes.add_picture(path, Inches(x), Inches(y), width=Inches(w_in), height=Inches(h_in))
    return w_in

def figlabel(s, x, y, w, txt, align=PP_ALIGN.CENTER):
    tb(s, x, y, w, 0.32, [[R(txt, 14, True, GREY)]], align=align)

# ---------------- P1 cover ----------------
s = new_slide()
tb(s, 1.0, 0.85, 11.3, 0.5, [[R("计算机学院 · 问题求解实战课程  ｜  CEM-SDD-0001  V1.3", 16, True, CLAY)]])
bar = s.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(1.0), Inches(1.62), Inches(0.07), Inches(2.35))
bar.fill.solid(); bar.fill.fore_color.rgb = CLAY; bar.line.fill.background(); bar.shadow.inherit = False
tb(s, 1.35, 1.55, 11.0, 1.3, [[R("校园活动组队平台", 54, True, INK, DISPLAY)]])
tb(s, 1.35, 2.95, 11.0, 0.7, [[R("系统概要设计", 28, True)]])
tb(s, 1.35, 3.70, 11.0, 0.5, [[R("基于单体分层架构与 MySQL 8.4 事务一致性的名额、候补与治理设计", 16, False, GREY)]])
hairline(s, 1.0, 4.35, 11.33)
tb(s, 1.0, 4.60, 11.3, 1.6, [
    [R("陈子逸小组 · 陈子逸  张梓轩  吉浩铭  唐裕翔", 16)],
    [R("指导老师  陈正茂", 16)],
    [R("需求基线  CEM-SRS-0001  V1.1  ｜  2026 年 11 月", 16)],
], space_after=10)
footer(s, 1)
notes(s, "约15秒：校园活动组队平台系统概要设计。说明书编号 CEM-SDD-0001，版本 V1.3，需求基线 CEM-SRS-0001 V1.1。汇报小组：陈子逸小组，指导老师：陈正茂。")

# ---------------- P2 目录 ----------------
s = new_slide()
header(s, "目录", "汇报目录与设计主线")
card(s, 1.0, 1.65, 11.33, 5.15)
rows = [
    ("01", "问题与规则基线", "第 1–3 章：业务痛点、三大铁律、范围边界与规则基线"),
    ("02", "架构与事务防线", "第 4–5 章：单机同源部署、五层架构、行锁事务与六大不变式"),
    ("03", "核心逻辑与治理", "第 6 章：模块协作、报名候补、同事务通知、信用重算与独立复核"),
    ("04", "V1.3 数据与约束", "第 7 章：概念模型、25 张物理表、生成列唯一约束与附件保全"),
    ("05", "部署、验证与收口", "第 8–13 章及附录 B：备份恢复、性能目标、实施路线与开放问题"),
]
y = 1.92
for i, (num, title, desc) in enumerate(rows):
    tb(s, 1.35, y, 0.75, 0.5, [[R(num, 20, True, CLAY)]])
    tb(s, 2.15, y + 0.03, 9.8, 0.5, [[R(title + "　", 17, True), R(desc, 15)]])
    y += 0.72
    if i < 4:
        hairline(s, 1.35, y, 10.63)
        y += 0.24
footer(s, 2)
notes(s, "约20秒：汇报共五部分：问题与规则基线、架构与事务防线、核心逻辑与治理、V1.3 数据与约束、部署验证与收口，对应说明书第 1 至 13 章。")

# ---------------- P3 痛点、铁律与基线 ----------------
s = new_slide()
header(s, "01 · 问题与规则基线", "业务痛点、三大铁律与规则基线（第 1–3 章）")
card(s, 1.0, 1.65, 5.55, 5.15)
tb(s, 1.30, 1.85, 5.0, 0.4, [[R("三大设计铁律", 17, True, CLAY)]])
bullets(s, 1.30, 2.32, 5.0, 2.2, [
    ("名额真实", " —— 0 ≤ 正式＋有效预留 ≤ 容量"),
    ("队列有序", " —— 按序递补，队列存在时禁抢空缺"),
    ("状态可追溯", " —— 历史、变更、出勤版本与复核全链留痕"),
], size=15, space_after=10)
hairline(s, 1.30, 4.05, 4.95)
tb(s, 1.30, 4.22, 5.0, 0.4, [[R("首版边界", 17, True, CLAY)]])
bullets(s, 1.30, 4.68, 5.0, 1.95, [
    ("固定 3 类", " —— 羽毛球 / 桌游 / 学习组"),
    ("组织者＝创建者", " —— 自动授发起人职责，参加仍须自行报名"),
    ("明确不做", " —— 最低成团、自动延期、支付、场地预约、地图、校内统一认证"),
], size=15, space_after=10)
card(s, 6.78, 1.65, 5.55, 5.15)
tb(s, 7.08, 1.85, 5.0, 0.4, [[R("交付规模", 17, True, CLAY)]])
tb(s, 7.08, 2.32, 5.0, 0.75, [
    [R("10 个业务模块（CEM-01～10）＋ CEM-COM", 15)],
    [R("38 个用例 · 22 个验收场景（AT-01～22）", 15)],
], space_after=8)
hairline(s, 7.08, 3.15, 4.95)
tb(s, 7.08, 3.32, 5.0, 0.4, [[R("统一规则基线（表 2.1）", 17, True, CLAY)]])
bullets(s, 7.08, 3.78, 5.0, 2.85, [
    ("时间", " —— UTC 秒级存储、Asia/Shanghai 显示；now＜deadline≤start＜end"),
    ("候补邀请", " —— 有效期 min（发出＋10 分钟， 截止）；改期仅能缩短"),
    ("签到核对", " —— 开始前 15 分至开始后 30 分，6 位码 5 分钟轮换；结束 24 小时内核对"),
    ("信用申诉", " —— 初始 100（0～100），到场＋2 / 核实缺席－10；可查询起 7 日内申诉"),
    ("任务与会话", " —— 30 秒扫描 / 60 秒完成；会话闲置 30 分、绝对 12 小时；封禁 1～30 日；管理员 ≥2 名"),
], size=14, space_after=9)
footer(s, 3)
notes(s, "约30秒：三条设计铁律：名额真实、队列有序、状态可追溯。首版范围固定三类：羽毛球、桌游、学习组；组织者即创建者，参加活动同样需要报名。交付规模：10 个模块、38 个用例、22 个验收场景。统一规则基线集中在表 2.1，包含时间、邀请、签到、信用、会话五类口径，后续章节全部引用该表。")

# ---------------- P4 运行环境与物理部署 ----------------
s = new_slide()
header(s, "02 · 架构与事务防线", "运行环境与物理部署架构（第 4 章 · 5.1）")
card(s, 1.0, 1.65, 7.85, 5.15)
bullets(s, 1.35, 1.95, 7.2, 4.6, [
    ("技术栈", " —— Java 17 ＋ Spring Boot 3.x ＋ Vue 3 ＋ MySQL 8.4 LTS（InnoDB / utf8mb4 / Connector/J）＋ Cookie 会话"),
    ("硬件下限", " —— 服务端 4 核 8GB、≥20GB 可用磁盘（附件与备份另计）"),
    ("多端适配", " —— 客户端 Chrome / Edge，验收检查 360px / 768px / 1366px 三档响应式"),
    ("同源部署", " —— Spring Boot 同源托管静态资源与 /api/v1；演示监听 8080，公网经 443 反向代理接入"),
    ("网络隔离", " —— 数据库端口与本地附件目录不对外开放"),
], size=16, space_after=16)
figlabel(s, 9.10, 1.65, 3.23, "图 5.1 系统物理结构")
pic_h(s, os.path.join(FIGS, "fig5.1-physical.png"), 9.22, 2.02, 4.78)
footer(s, 4)
notes(s, "约25秒：运行环境与部署：Java 17、Spring Boot 3、Vue 3、MySQL 8.4 LTS。单机同源部署，后端同时提供静态页面与 /api/v1 接口；数据库端口与附件目录不对外，公网经 443 反向代理接入。硬件下限 4 核 8GB，客户端适配 360、768、1366 三档宽度。")

# ---------------- P5 分层架构 ----------------
s = new_slide()
header(s, "02 · 架构与事务防线", "软件分层架构、单一规则源与角色边界（5.2）")
figlabel(s, 1.0, 1.65, 6.10, "图 5.2 软件分层与公共能力")
pic_w(s, os.path.join(FIGS, "fig5.2-layered.png"), 1.0, 2.02, 6.10)
card(s, 7.33, 1.65, 5.0, 5.15)
bullets(s, 7.63, 1.92, 4.45, 4.65, [
    ("五层单向依赖", " —— 表示 → 接口 → 业务 → 数据访问 → 持久，依赖只向下"),
    ("单一规则源", " —— 在线接口与周期任务共用同一业务 Service，Controller 不绕过业务层直改状态"),
    ("公共支持 CEM-COM", " —— 鉴权、校验、权威时间、事务、幂等、错误码、文件访问与审计"),
    ("四大角色", " —— 普通用户 / 活动组织者（职责限定作用域）/ 平台管理员（独立子类型）/ 系统定时器（无人工治理权）"),
], size=15, space_after=14)
footer(s, 5)
notes(s, "约30秒：软件分层共五层，依赖只向下。单一规则源：网页请求与定时任务调用同一套业务 Service，接口层不绕过业务层直接改状态，容量与信用规则全系统只有一份实现。公共能力集中在 CEM-COM。四个角色：普通用户、活动组织者、平台管理员、系统定时器，权限边界互不越界。")

# ---------------- P6 事务防线与不变式 ----------------
s = new_slide()
header(s, "02 · 架构与事务防线", "并发事务防线与六大核心不变式（5.3–5.4）★")
card(s, 1.0, 1.65, 5.55, 5.15)
tb(s, 1.30, 1.85, 5.0, 0.4, [[R("事务与并发四重防线", 17, True, CLAY)]])
bullets(s, 1.30, 2.32, 5.0, 4.3, [
    ("隔离与锁后取时", " —— 显式 READ COMMITTED；取得全部必要行锁后，以新语句 SELECT UTC_TIMESTAMP(0) 取秒级权威时间"),
    ("锁序防死锁", " —— 先锁用户行、再锁活动行，跨活动按 activity_id 升序；死锁 1213 / 超时 1205 整笔回滚、沿用幂等键有限重试"),
    ("不设可写人数缓存", " —— 正式与有效预留由权威表实时计算，锁外余量仅作快照展示"),
    ("同事务闭环", " —— 业务状态＋历史＋待发布通知＋去重结果同事务原子提交"),
], size=15, space_after=12)
card(s, 6.78, 1.65, 5.55, 5.15)
tb(s, 7.08, 1.85, 5.0, 0.4, [[R("六大核心不变式（表 5.1）", 17, True, CLAY)]])
inv = [
    ("INV-01", " 0≤正式＋有效预留≤容量 —— 行锁＋事务内重核"),
    ("INV-02", " 同人同活动最多 1 条有效参与 —— 生成列唯一索引"),
    ("INV-03", " 每个邀请最多 1 个终态 —— PENDING＋version 条件更新"),
    ("INV-04", " 队列存在时不抢空缺 —— 先清到期并递补，再处理新请求"),
    ("INV-05", " 更正可追溯、结算不重复 —— 出勤版本＋结算唯一键＋序列重算"),
    ("INV-06", " 取消后不再报名/递补/签到 —— 生命周期与下架分离、写入重核"),
]
paras = []
for code, rest in inv:
    paras.append([R(code, 14, True, CLAY), R(rest, 14)])
tb(s, 7.08, 2.32, 5.0, 4.3, paras, space_after=13, line_spacing=1.15)
footer(s, 6)
notes(s, "约45秒：并发事务四重防线：隔离级别显式 READ COMMITTED；取得全部行锁后以新语句取数据库权威时间；锁顺序固定防死锁；正式与预留人数由权威表实时计算，不设可写缓存；业务状态、历史、通知、去重同事务提交。六大不变式 INV-01 至 INV-06 是验收清单：并发抢最后一个名额、同一邀请接受两次、活动取消后签到，三类违反场景都必须被挡住。")

# ---------------- P7 模块全景 ----------------
s = new_slide()
header(s, "03 · 核心逻辑与治理", "CSCI 逻辑结构：10 大业务模块协作全景（6.1）")
figlabel(s, 1.0, 1.58, 11.33, "图 6.1 模块协作与业务调用方向")
pic_w(s, os.path.join(FIGS, "fig6.1-modules.png"), 1.27, 1.95, 10.80)
tb(s, 1.0, 6.42, 11.33, 0.55, [
    [R("CEM-01 用户与权限 · 02 活动浏览 · 03 活动管理 · 04 报名管理 · 05 候补管理", 14, True)],
    [R("CEM-06 个人查询 · 07 通知管理 · 08 出勤反馈 · 09 平台治理 · 10 定时任务", 14, True)],
], align=PP_ALIGN.CENTER, space_after=2)
footer(s, 7)
notes(s, "约25秒：十个业务模块的协作关系：报名、候补、出勤、治理的结果统一汇入 CEM-07 通知管理送达；CEM-10 定时任务调用同一套业务服务执行补扫。各模块职责见图下方索引，具体机制在后续三页展开。")

# ---------------- P8 CEM-01/02/03/06 ----------------
s = new_slide()
header(s, "03 · 核心逻辑与治理", "安全访问、活动管理与个人视图（CEM-01/02/03/06）")
card(s, 1.0, 1.65, 5.55, 5.15)
tb(s, 1.30, 1.85, 5.0, 0.4, [[R("CEM-01 用户与安全访问", 17, True, CLAY)]])
bullets(s, 1.30, 2.32, 5.0, 4.3, [
    ("凭据防线", " —— 拟选 Argon2id 独立盐散列（验收机上调节成本参数）；≥128 位随机恢复码仅存校验值"),
    ("单当前会话", " —— 每用户最多 1 条当前会话，再次登录原子轮换；HttpOnly / Secure / SameSite ＋ CSRF 校验"),
    ("受限会话隔离", " —— 封禁账号登录后仅可看本人处置决定、相关申诉与恢复入口"),
], size=15, space_after=12)
card(s, 6.78, 1.65, 5.55, 5.15)
tb(s, 7.08, 1.85, 5.0, 0.4, [[R("CEM-02 / 03 / 06 活动与个人视图", 17, True, CLAY)]])
bullets(s, 7.08, 2.32, 5.0, 4.3, [
    ("大厅与详情（02）", " —— 固定 3 类、分页上限 50、去空格关键词搜索；详情按访问范围裁剪字段，不泄露私人联系方式"),
    ("活动管理（03）", " —— 创建自动授发起人职责、不自动报名；改期比对成员冲突并通知、不静默取消、仅许缩短邀请期限；取消不可逆，移出限开始前并记重报限制"),
    ("个人活动（06）", " —— joined / waiting / created / history 四个只读视图，服务端按会话过滤"),
], size=15, space_after=12)
footer(s, 8)
notes(s, "约30秒：CEM-01 用户与安全：密码拟选 Argon2id 散列，成本参数在验收机上调节；每人只保留一条当前会话；封禁账号登录后仅能查看本人处置与申诉。CEM-02、03、06：大厅固定三类与分页上限，活动改期不静默取消，组织者创建活动不自动占名额，个人视图分 joined、waiting、created、history 四类。")

# ---------------- P9 报名与候补 ----------------
s = new_slide()
header(s, "03 · 核心逻辑与治理", "报名容量分配与候补三层状态机（CEM-04/05）★")
figlabel(s, 1.0, 1.65, 3.89, "图 6.4 报名容量分配流程")
pic_h(s, os.path.join(FIGS, "fig6.4-signup-flow.png"), 1.05, 2.02, 4.80)
card(s, 5.20, 1.65, 7.13, 2.50)
tb(s, 5.50, 1.82, 6.55, 0.4, [[R("CEM-04 报名并发分配与时间冲突", 17, True, CLAY)]])
bullets(s, 5.50, 2.28, 6.55, 1.75, [
    ("队首优先与幂等", " —— 事务内先清理到期邀请；有待分配队列时新请求以新 participation_id 进队尾，严禁抢占空缺"),
    ("时间冲突二次确认", " —— 半开区间 max（s1,s2）＜min（e1,e2）判定，首尾相接不冲突；冲突先释放事务返摘要，确认绑定 version 后重算提交"),
], size=15, space_after=10)
card(s, 5.20, 4.30, 7.13, 2.50)
tb(s, 5.50, 4.47, 6.55, 0.4, [[R("CEM-05 候补递补与三层状态解耦", 17, True, CLAY)]])
bullets(s, 5.50, 4.93, 6.55, 1.75, [
    ("确定性排序", " —— 按（queue_at, participation_id）升序递补；一条报名最多获邀一次"),
    ("三层独立状态机", " —— 活动生命周期（与下架标记分离）/ 报名状态 / 邀请状态；expires_at＝min（发出＋10 分钟， deadline），扫描延迟不延长期限；消息已读 ≠ 接受邀请"),
], size=15, space_after=10)
footer(s, 9)
notes(s, "约50秒：报名容量分配流程：事务内先清理到期邀请再分配名额；存在候补队列时新请求只能进入队尾。时间冲突用半开区间判定，冲突时先释放事务、返回摘要，用户二次确认并绑定版本号后重算提交。候补递补按入队时间与报名编号确定性排序；邀请有效期取发出后 10 分钟与报名截止的较早值。退出后重报生成新记录，旧终态保留不覆盖。流程图分支细节见说明书 6.5、6.6 节。")

# ---------------- P10 通知、出勤信用、治理 ----------------
s = new_slide()
header(s, "03 · 核心逻辑与治理", "同事务通知、出勤信用重算与独立治理（CEM-07～10）★")
card(s, 1.0, 1.65, 6.90, 1.62)
tb(s, 1.28, 1.78, 6.35, 0.38, [[R("1 · 同事务通知（CEM-07）", 16, True, CLAY)]])
tb(s, 1.28, 2.18, 6.35, 1.0, [
    [R("待发布状态合入 notification（status＝0），不另设 outbox 表；UNIQUE（event_key, recipient_id）防重，拟 1 秒轮询只发布不重做业务；7 日申诉期自 available_at 起算", 14)],
], space_after=4)
card(s, 1.0, 3.42, 6.90, 1.62)
tb(s, 1.28, 3.55, 6.35, 0.38, [[R("2 · 签到分离与信用序列重算（CEM-08 / 10）", 16, True, CLAY)]])
tb(s, 1.28, 3.95, 6.35, 1.0, [
    [R("签到窗 [start－15m, min（start＋30m, end）），6 位码 5 分钟轮换；按开始时资格快照、24 小时内核对；评价限结束且到场（1–5 分）；出勤更正后按（结束时间, activity_id, participation_id）序列重算，记 credit_recalc_history", 14)],
], space_after=4)
card(s, 1.0, 5.19, 6.90, 1.62)
tb(s, 1.28, 5.32, 6.35, 0.38, [[R("3 · 独立回避治理与任务补扫（CEM-09 / 10）", 16, True, CLAY)]])
tb(s, 1.28, 5.72, 6.35, 1.0, [
    [R("administrator 独立于组织者，不得封自己或唯一管理员；处置进度以 execution_state 追踪；申诉复核人回避原处理人、结果另存并保留前驱链；30 秒任务依据持久状态无游标补扫，不设 job_run 表", 14)],
], space_after=4)
figlabel(s, 8.17, 1.65, 4.16, "图 6.11 治理流程（下半段）")
pic_h(s, os.path.join(FIGS, "fig6.11-lower.png"), 8.17, 2.02, 4.80)
footer(s, 10)
notes(s, "约45秒：三项机制。一，同事务通知：业务提交时通知以待发布状态写入 notification 表，发布任务只改状态、不重做业务，申诉期从消息首次可查询时刻起算。二，出勤与信用：签到与核对分离，出勤更正后信用按时间序列重算。三，平台治理：复核人回避原处理人，处置进度由 execution_state 追踪。右图为治理流程下半段：保存治理决定、执行处置清单、信用事实更正触发重算、生成当事人通知并保留申诉入口；全图见说明书图 6.11。")

# ---------------- P11 概念模型一 ----------------
s = new_slide()
header(s, "04 · V1.3 数据与约束", "概念模型（一）与 25 张物理表五域全景（7.1–7.2）")
figlabel(s, 1.0, 1.60, 5.00, "图 7.1 活动报名与消息顶层 E-R 图")
pic_w(s, os.path.join(FIGS, "fig7.1-er-signup.png"), 1.0, 1.97, 5.00)
card(s, 6.35, 1.65, 5.98, 5.15)
tb(s, 6.60, 1.80, 5.50, 0.4, [[R("V1.3 概念模型核心重构", 17, True, CLAY)]])
bullets(s, 6.60, 2.26, 5.50, 1.9, [
    ("报名记录与邀请分离", " —— 报名 1:0..N、邀请 1:0..1"),
    ("职责三元联系 N:1:N", " —— 至多 1 个当前职责"),
    ("通知双角色", " —— 同一用户分饰发送与接收，不开放私聊"),
], size=14, space_after=4)
tb(s, 6.60, 3.80, 5.50, 0.4, [[R("25 张物理表 · 五大业务域", 17, True, CLAY)]])
tb(s, 6.60, 4.18, 5.50, 2.40, [
    [R("身份会话（4）", 14, True), R(" users、administrator、auth_session、recovery_request", 14)],
    [R("活动职责（4）", 14, True), R(" activity、duty_type、activity_duty、activity_change", 14)],
    [R("报名候补（4）", 14, True), R(" participation、participation_history、invitation、activity_restriction", 14)],
    [R("签到信用（7）", 14, True), R(" checkin_code、checkin、attendance、attendance_revision、feedback、credit_entry、credit_recalc_history", 14)],
    [R("治理支持（6）", 14, True), R(" governance_decision、complaint、appeal、evidence_file、notification、request_dedup", 14)],
 ], space_after=1, line_spacing=0.95)
footer(s, 11)
notes(s, "约30秒：V1.3 概念模型三处重构：报名记录与递补邀请分离；用户与活动之间增加职责三元联系；通知由同一用户实体分饰发送与接收。物理层共 25 张表，按身份会话、活动职责、报名候补、签到信用、治理支持五域分组。左图基数细节见说明书第 7 章。")

# ---------------- P12 概念模型二 ----------------
s = new_slide()
header(s, "04 · V1.3 数据与约束", "概念模型（二）、生成列索引与附件保全（7.1 / 7.3–7.4）")
figlabel(s, 1.0, 1.60, 7.30, "图 7.2 治理与活动质量顶层 E-R 图")
pic_w(s, os.path.join(FIGS, "fig7.2-er-governance.png"), 1.0, 1.97, 7.30)
tb(s, 1.0, 6.35, 7.30, 0.4, [[R("基数与字段细节见说明书 §7.1 图 7.2", 14, False, GREY)]], align=PP_ALIGN.CENTER)
card(s, 8.58, 1.65, 3.75, 1.62)
tb(s, 8.82, 1.78, 3.30, 0.38, [[R("治理建模细节", 16, True, CLAY)]])
tb(s, 8.82, 2.18, 3.30, 1.0, [[R("administrator 为 users 可选子类型（1:0..1）；申诉统一指向原处理决定；证明附件三归属互斥", 14)]], space_after=4)
card(s, 8.58, 3.42, 3.75, 1.62)
tb(s, 8.82, 3.55, 3.30, 0.38, [[R("生成列唯一索引", 16, True, CLAY)]])
tb(s, 8.82, 3.95, 3.30, 1.0, [[R("active_slot：有效状态→1、余→NULL，唯一键防重且容历史重报；owner_slot 同理保每活动至多 1 名发起人", 14)]], space_after=4)
card(s, 8.58, 5.19, 3.75, 1.62)
tb(s, 8.82, 5.32, 3.30, 0.38, [[R("附件安全与保全", 16, True, CLAY)]])
tb(s, 8.82, 5.72, 3.30, 1.0, [[R("每次 ≤5 件、每件 ≤5MB、限 PNG/JPEG/PDF 三重校验；随机 storage_key 存静态根外、下载鉴权；首版不自动删争议证据", 14)]], space_after=4)
footer(s, 12)
notes(s, "约35秒：治理侧概念模型：管理员是用户的可选子类型；申诉统一指向原处理决定；证明附件只能属于举报、申诉、恢复申请三者之一。生成列唯一索引：MySQL 无部分唯一索引，用生成列把有效状态映射为 1、终态映射为 NULL，唯一键既防重复报名，又允许退出后保留历史并重报。附件校验：扩展名、MIME、文件魔数三重校验，存储在静态根目录之外，下载需鉴权，争议证据首版不自动删除。")

# ---------------- P13 部署与备份恢复 ----------------
s = new_slide()
header(s, "05 · 部署、验证与收口", "单机部署、运行目录与备份恢复演练（第 8–9 章）")
card(s, 1.0, 1.65, 7.85, 5.15)
bullets(s, 1.35, 1.92, 7.2, 4.65, [
    ("单机同源发布", " —— 前端静态产物置后端目录打包为可执行 JAR，敏感参数外置配置注入"),
    ("初始化纪律", " —— 3 个固定类别、职责字典、禁用登录的系统身份、≥2 名管理员；严禁默认通用密码；60 秒演示邀请窗口须明确标识"),
    ("运行目录", " —— campus-team/：app（只读 JAR）/ config / data/evidence / data/staging / logs / backup（7 份）/ scripts / release"),
    ("一致性备份", " —— 每日低峰 mysqldump --single-transaction，同时备份证据文件、迁移版本与校验清单，保留最近 7 份成功备份"),
    ("恢复演练目标", " —— 恢复 ≤30 分钟、数据丢失窗口 ≤24 小时（设计目标，须演练验证）；隔离导入校验外键与容量不变式后切换，并执行任务补扫"),
], size=15, space_after=13)
figlabel(s, 9.10, 1.65, 3.23, "图 8.1 发布备份与恢复流程")
pic_h(s, os.path.join(FIGS, "fig8.1-backup-flow.png"), 9.22, 2.02, 4.80)
footer(s, 13)
notes(s, "约25秒：单机部署：可执行 JAR 加外置配置。初始化内容：三个固定类别、职责字典、至少两名管理员，不设默认通用密码。备份策略：每日低峰一致性备份，数据库与证据文件同时备份，保留最近 7 份。恢复目标 30 分钟、数据丢失窗口 24 小时，均为设计目标，需通过恢复演练验证。")

# ---------------- P14 性能、API 与出错 ----------------
s = new_slide()
header(s, "05 · 部署、验证与收口", "性能目标、API 规范与出错处理（第 10–11 章）")
card(s, 1.0, 1.65, 5.55, 5.15)
tb(s, 1.30, 1.85, 5.0, 0.4, [[R("性能目标（设计目标 · 待实测）", 17, True, CLAY)]])
bullets(s, 1.30, 2.32, 5.0, 4.3, [
    ("规模基线", " —— ≥100 账号、1,000 活动、10,000 参与记录、20 用户并发"),
    ("响应目标", " —— 查询/登录/签到/通知 P95 ≤2 秒；报名/退出/移出/确认 P95 ≤3 秒；通知 ≤5 秒可查询；定时任务 ≤60 秒"),
    ("并发验证场景", " —— 容量 4 的活动 20 账号并发抢报（正式 4＋候补 16）；期限相等、接受与超时竞争、取消与确认竞争、停机补扫"),
], size=15, space_after=12)
card(s, 6.78, 1.65, 5.55, 5.15)
tb(s, 7.08, 1.85, 5.0, 0.4, [[R("API 契约与分级容错", 17, True, CLAY)]])
bullets(s, 7.08, 2.32, 5.0, 4.3, [
    ("接口约定", " —— 前缀 /api/v1；GET 不执行用户业务写操作；BIGINT 标识转十进制字符串；响应含 serverTime＋traceId"),
    ("幂等与版本", " —— Idempotency-Key 用于发布、邀请响应、治理决定等易重试入口；其余写操作以 version 乐观锁防覆盖"),
    ("409 冲突四类", " —— VERSION_CONFLICT / CONFLICT_CONFIRM_REQUIRED / INVITATION_EXPIRED / IDEMPOTENCY_CONFLICT；另 429 限流、503 整笔回滚"),
    ("不泄露实现", " —— 严禁向外暴露 SQL、类名与物理路径"),
], size=15, space_after=12)
footer(s, 14)
notes(s, "约30秒：性能指标全部为设计目标，实施后按验收场景实测，文档不预填通过结论。API 契约：统一前缀 /api/v1；BIGINT 标识转字符串传输，防止前端精度丢失；冲突用四类 409 错误码区分；幂等键只用于易重试入口，其余写操作以 version 防覆盖；错误响应只返回业务码与可读提示，不暴露 SQL、类名与物理路径。")

# ---------------- P15 路线、追踪与开放问题 ----------------
s = new_slide()
header(s, "05 · 部署、验证与收口", "实施路线、追踪闭环与待关闭问题（第 12–13 章 · 附录 B）")
card(s, 1.0, 1.65, 11.33, 1.55)
phases = [
    ("Phase 1 底座", "25 表迁移 / 身份 / 活动"),
    ("Phase 2 P0 闭环", "报名 / 候补 / 同事务通知 / 补扫"),
    ("Phase 3 P1 全量", "出勤 / 信用重算 / 评价 / 恢复 / 治理"),
    ("Phase 4 验收演练", "20 并发压测 / 30 分钟恢复演练"),
]
x = 1.30
for i, (t1, t2) in enumerate(phases):
    tb(s, x, 1.88, 2.62, 1.1, [[R(t1, 16, True, CLAY)], [R(t2, 14)]], space_after=6)
    x += 2.72
    if i < 3:
        tb(s, x - 0.42, 2.02, 0.35, 0.5, [[R("›", 20, True, GREY)]])
        vhairline(s, x - 0.02, 1.85, 1.15)
        x += 0.10
card(s, 1.0, 3.35, 11.33, 2.55)
tb(s, 1.30, 3.52, 10.7, 0.4, [[R("实施前需关闭的 6 项开放问题（表 13.1）", 17, True, CLAY)]])
tb(s, 1.30, 4.00, 5.25, 1.75, [
    [R("01 依赖补丁版本冻结", 14, True), R(" —— 提交构建与锁文件、可重复构建记录", 14)],
    [R("02 管理员与工作日日历", 14, True), R(" —— 登记授权回避流程与排班", 14)],
    [R("03 人工恢复核验材料", 14, True), R(" —— 明确归属核验材料与拒绝标准", 14)],
], space_after=9)
tb(s, 6.85, 4.00, 5.25, 1.75, [
    [R("04 证据与审计保存期限", 14, True), R(" —— 明确保留清理规则", 14)],
    [R("05 实测性能与恢复能力", 14, True), R(" —— 形成 AT-01～22 实测与演练记录", 14)],
    [R("06 公网部署参数", 14, True), R(" —— 证书、域名、代理信任与磁盘告警", 14)],
], space_after=9)
tb(s, 1.0, 6.12, 11.33, 0.5, [
    [R("追踪闭环：", 15, True, CLAY), R("CEM-USR-0001～0054 → 10 个业务模块 → 38 个用例（UC）→ 22 个验收场景（AT），100% 映射覆盖", 15, True)],
], align=PP_ALIGN.CENTER)
footer(s, 15)
notes(s, "约30秒：实施路线四阶段：底座、P0 闭环、P1 全量、验收演练。实施前需关闭六项开放问题，每项均有明确关闭条件。追踪闭环：54 条用户需求、10 个业务模块、38 个用例、22 个验收场景全程映射可追踪。")

# ---------------- P16 封底 ----------------
s = new_slide()
tb(s, 1.0, 0.85, 11.3, 0.5, [[R("总结", 16, True, CLAY)]])
card(s, 1.0, 1.55, 11.33, 2.20)
tb(s, 1.35, 1.85, 10.63, 1.6, [
    [R("以单体分层统一规则入口，", 20, True)],
    [R("以行锁＋生成列唯一约束守住名额真相，", 20, True)],
    [R("以同事务通知＋版本审计构建可追溯、可复核的校园组队平台。", 20, True)],
], space_after=10, line_spacing=1.2)
claybar(s, 6.17, 4.02, 1.0)
tb(s, 1.0, 4.20, 11.33, 1.1, [[R("感谢聆听", 50, True, INK, DISPLAY)]], align=PP_ALIGN.CENTER)
tb(s, 1.0, 5.35, 11.33, 0.5, [[R("恳请老师批评指正", 20, True, CLAY)]], align=PP_ALIGN.CENTER)
tb(s, 1.0, 6.15, 11.33, 0.5, [[R("陈子逸小组（陈子逸、张梓轩、吉浩铭、唐裕翔）｜《问题求解实战》课程｜2026 年 11 月", 16, False, GREY)]], align=PP_ALIGN.CENTER)
footer(s, 16)
notes(s, "约15秒：总结：单体分层统一规则入口；行锁与生成列唯一约束守住名额真相；同事务通知与版本审计保证全过程可追溯、可复核。")

# ---------------- Fonts fix: a:ea everywhere ----------------
def fix_fonts(slide):
    for shape in slide.shapes:
        if not shape.has_text_frame:
            continue
        for para in shape.text_frame.paragraphs:
            for run in para.runs:
                size = run.font.size.pt if run.font.size is not None else 0
                name = DISPLAY if (run.text.strip() in ("校园活动组队平台", "感谢聆听") and size >= 50) else SERIF
                run.font.name = name
                rPr = run._r.get_or_add_rPr()
                for ea in rPr.findall(qn("a:ea")):
                    rPr.remove(ea)
                rPr.append(rPr.makeelement(qn("a:ea"), {"typeface": name}))

for slide in prs.slides:
    fix_fonts(slide)
    if slide.has_notes_slide:
        fix_fonts(slide.notes_slide)

prs.save(OUT)
print(OUT)

import re
total = 0
times = []
for slide in prs.slides:
    txt = slide.notes_slide.placeholders[1].text
    m = re.match(r"^约\d+秒：", txt)
    hint = m.group(0) if m else ""
    times.append(hint)
    body = txt[len(hint):]
    total += sum(1 for ch in body if "\u4e00" <= ch <= "\u9fff")
print("slides:", len(prs.slides))
print("time hints:", times)
print("notes Chinese chars (excluding time hints):", total)
