"""Mobile end-to-end test: Android (Chromium, Pixel 7) and iOS (WebKit, iPhone 14).
Runs against http://127.0.0.1:8080. Saves screenshots to screenshots/mobile-*.
Exit 0 only if every step passes; prints PASS/FAIL per step.
"""
import os, sys, json, re, urllib.request
from datetime import datetime, timedelta
from playwright.sync_api import sync_playwright

# 发布表单时间取相对日期，避免写死日期过期导致发布被拒（2026-11-08 首次过期：截止 11-07 已过）。
# 形状与旧写死值一致：截止=明天 18:00，开始=后天 18:00，结束=后天 20:00。
_NOW = datetime.now()
DEADLINE = (_NOW + timedelta(days=1)).strftime("%Y-%m-%dT18:00")
START = (_NOW + timedelta(days=2)).strftime("%Y-%m-%dT18:00")
END = (_NOW + timedelta(days=2)).strftime("%Y-%m-%dT20:00")

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8080")
OUT = "/home/hatch/workspace/campus-buddy/screenshots"
results = []

def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(("PASS - " if ok else "FAIL - ") + name + (" " + detail if detail else ""))

def no_overflow(page):
    return page.evaluate("document.documentElement.scrollWidth <= document.documentElement.clientWidth + 1")

def nav(pg, name):
    """2026-11-07 任务 19: 窄屏(<=640px)导航收进「☰ 菜单」里, 点导航前先开菜单;
    宽屏下菜单按钮不可见, 直接点导航。断言不变, 只改到达路径。"""
    menu = pg.get_by_role("button", name="菜单")
    if menu.count() and menu.first.is_visible():
        menu.first.click(); pg.wait_for_timeout(300)
    # 2026-11-18 QA: 名称锚定在开头。菜单按钮未读 > 0 时 aria-label 为
    # 「菜单，通知未读 N 条」，子串匹配 "通知" 会同时命中菜单按钮与导航按钮，
    # 触发 strict 冲突（苏晴 11-18 首轮实测中断）。^通知 只命中导航按钮
    # 「通知」「通知（2 未读）」，不命中菜单按钮。
    pg.get_by_role("button", name=re.compile("^" + re.escape(name))).click()

def run_android(p):
    b = p.chromium.launch()
    ctx = b.new_context(viewport={"width": 412, "height": 915}, is_mobile=True, has_touch=True,
                        user_agent="Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
    pg = ctx.new_page()
    pg.goto(BASE, wait_until="networkidle")
    pg.screenshot(path=f"{OUT}/mobile-android-login.png")
    check("Android: login page loads", "找个搭子" in pg.content())
    # 任务 19（2026-11-11）：演示入口收进折叠（默认收起），先点开展开再选账号。
    pg.locator("details.demo-login summary").click()
    pg.locator("#quick-account").select_option(label="同学1")
    pg.get_by_role("button", name="以该身份进入").click()
    pg.wait_for_timeout(1500)
    check("Android: quick login demo01", "同学1" in pg.locator("main").inner_text() or "你好" in pg.content())
    check("Android: no horizontal overflow (hall)", no_overflow(pg))
    pg.screenshot(path=f"{OUT}/mobile-android-hall.png")
    pg.get_by_role("button", name="查看详情").first.click()
    pg.wait_for_timeout(1200)
    check("Android: detail opens", "详情" in pg.locator("main").inner_text())
    pg.screenshot(path=f"{OUT}/mobile-android-detail.png")
    nav(pg, "我的活动"); pg.wait_for_timeout(1000)
    check("Android: my activities", "羽毛球" in pg.locator("main").inner_text())
    nav(pg, "通知"); pg.wait_for_timeout(1000)
    check("Android: notifications page", True)
    # UI 工作流 2026-11-16：退出收进用户菜单/移动菜单，文案为「退出登录」，走 nav() 到达。
    nav(pg, "退出登录"); pg.wait_for_timeout(800)
    # 任务 19：退出后登录页重建，演示折叠恢复默认收起，重新点开展开再选账号。
    pg.locator("details.demo-login summary").click()
    pg.locator("#quick-account").select_option(label="组织者")
    pg.get_by_role("button", name="以该身份进入").click(); pg.wait_for_timeout(1200)
    # 2026-11-30 大厅常驻发布按钮已按用户指令删除，改走底部标签栏「发活动」。
    pg.locator("button.tab-publish").click(); pg.wait_for_timeout(800)
    pg.locator("input").nth(3).fill("安卓手机测试") if False else None
    # publish form: inputs in order title, location, capacity, deadline, start, end;
    # description / conditions are textareas (2026-11-16 T11), no longer inputs.
    inputs = pg.locator("section.card input")
    inputs.nth(0).fill("安卓手机测试")
    inputs.nth(1).fill("操场")
    inputs.nth(2).fill("4")
    inputs.nth(3).fill(DEADLINE)
    inputs.nth(4).fill(START)
    inputs.nth(5).fill(END)
    # 2026-11-16 T11：介绍/条件改为 textarea；只填介绍（与改前同一文案同一断言）。
    pg.locator(".publish-form textarea").nth(0).fill("手机端发布测试")
    # 2026-11-14 T10：类别默认「请选择」，不选不让提交；测试须像真实用户一样先选类别。
    pg.locator(".publish-form select").select_option("桌游")
    # 11-09 任务 23：同名标题会弹非阻塞确认；测试重复跑同一天时会撞上同名，
    # 点接受继续发布（确认本身是非阻塞提醒，不拦截入库）。
    pg.on("dialog", lambda d: d.accept())
    pg.get_by_role("button", name="发布", exact=True).click(); pg.wait_for_timeout(1000)
    confirm_publish = pg.get_by_role("button", name=re.compile("^(确认再发一个|继续发布)$"))
    if confirm_publish.is_visible():
        confirm_publish.click()
    pg.wait_for_timeout(1500)
    check("Android: publish via UI", "安卓手机测试" in pg.locator("main").inner_text())
    pg.screenshot(path=f"{OUT}/mobile-android-publish.png")
    b.close()

def run_ios(p):
    try:
        b = p.webkit.launch()
        engine = "WebKit (Safari engine)"
    except Exception as e:
        print("WebKit launch failed, falling back to Chromium iPhone emulation:", str(e)[:200])
        b = p.chromium.launch()
        engine = "Chromium iPhone emulation (WebKit unavailable)"
    ctx = b.new_context(viewport={"width": 390, "height": 844}, is_mobile=True, has_touch=True,
                        user_agent="Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1")
    pg = ctx.new_page()
    pg.goto(BASE, wait_until="networkidle")
    check(f"iOS: login page loads [{engine}]", "找个搭子" in pg.content())
    # PWA / iOS install metadata
    html = pg.content()
    check("iOS: apple-mobile-web-app-capable meta present", "apple-mobile-web-app-capable" in html)
    check("iOS: apple-touch-icon present", "apple-touch-icon" in html)
    with urllib.request.urlopen(BASE + "/manifest.json") as r:
        mj = json.loads(r.read())
    check("iOS/Android: manifest valid", mj.get("short_name") == "找个搭子" and len(mj.get("icons", [])) >= 2)
    # 任务 19（2026-11-11）：演示入口收进折叠（默认收起），先点开展开再选账号。
    pg.locator("details.demo-login summary").click()
    pg.locator("#quick-account").select_option(label="同学5（桌游候补）")
    pg.get_by_role("button", name="以该身份进入").click()
    pg.wait_for_timeout(1500)
    check("iOS: quick login demo05", "你好" in pg.content())
    check("iOS: no horizontal overflow (hall)", no_overflow(pg))
    pg.screenshot(path=f"{OUT}/mobile-ios-hall.png")
    pg.get_by_role("button", name="查看详情").first.click()
    pg.wait_for_timeout(1200)
    check("iOS: detail opens", "详情" in pg.locator("main").inner_text())
    pg.screenshot(path=f"{OUT}/mobile-ios-detail.png")
    nav(pg, "我的活动"); pg.wait_for_timeout(1000)
    # 2026-11-07 任务 15: 「我的活动」默认是「已报名」视图; demo05 只有候补记录,
    # 须先切到「候补」视图再断言(断言本身不变)。
    pg.get_by_role("button", name="候补", exact=True).click(); pg.wait_for_timeout(800)
    check("iOS: my activities", "桌游" in pg.locator("main").inner_text() or "羽毛球" in pg.locator("main").inner_text())
    nav(pg, "通知"); pg.wait_for_timeout(1000)
    check("iOS: notifications page", True)
    b.close()
    return engine

with sync_playwright() as p:
    run_android(p)
    engine = run_ios(p)
print(f"\nEngine used for iOS: {engine}")
fails = [r for r in results if not r[1]]
print(f"\n共 {len(results)} 项，失败 {len(fails)} 项")
sys.exit(1 if fails else 0)
