from pathlib import Path
import subprocess
import time
import urllib.request

from playwright.sync_api import sync_playwright, expect

from http_contract import PASSWORD, check, register, request, success
from test_governance_recovery import block_cancellation, create_activity
from test_outbox_contract import sql
from test_browser_removal import main as verify_removal

ROOT = Path(__file__).resolve().parents[3]
ARTIFACTS = ROOT / 'ops/build-out-20261125/evidence'
URL = 'http://127.0.0.1:4173'


def login(page, account):
    page.goto(URL)
    page.locator('#login-account').fill(account)
    page.locator('#login-password').fill(PASSWORD)
    page.locator('#login-submit').click()


def main():
    ARTIFACTS.mkdir(exist_ok=True)
    source = "import {preview} from '" + (ROOT / 'frontend/node_modules/vite/dist/node/index.js').as_uri() + "';"
    source += "await preview({root:" + repr(str(ROOT / 'frontend')) + ",configFile:"
    source += repr(str(ROOT / 'frontend/vite.config.js'))
    source += ",preview:{host:'127.0.0.1',port:4173,strictPort:true,proxy:{'/api':'http://127.0.0.1:8082'}}});"
    with open('/tmp/campus-buildout-browser-preview.log', 'w') as output:
        preview = subprocess.Popen(['node', '--input-type=module', '-e', source], stdout=output, stderr=output)
        try:
            for attempt in range(50):
                try:
                    urllib.request.urlopen(URL, timeout=1).close()
                    break
                except OSError:
                    time.sleep(0.2)
            account, _, _ = register('browsernormal')
            admin_account, admin, admin_id = register('browseradmin')
            restricted_account, restricted_old, restricted_id = register('browserlimited')
            sql(f'INSERT INTO administrator(user_id,enabled) VALUES ({int(admin_id)},1)')
            success('POST', f'/admin/users/{restricted_id}/ban', admin,
                    {'days': 1, 'reason': '浏览器受限账号流程验证'})
            with sync_playwright() as playwright:
                browser = playwright.chromium.launch(headless=True,
                    executable_path='/home/hatch/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome',
                    args=['--no-sandbox'])
                errors = []
                page = browser.new_page(viewport={'width': 1366, 'height': 900})
                page.on('pageerror', lambda failure: errors.append(str(failure)))
                login(page, account)
                expect(page.locator('#mobile-nav')).to_be_visible()
                page.locator('.user-menu-btn').click()
                page.locator('#account-actions').get_by_role('button', name='个人资料', exact=True).click()
                page.locator('#profile-nickname').fill('浏览器资料保存')
                page.locator('#profile-contact').fill('仅本人可见的验收内容')
                page.get_by_role('button', name='保存资料', exact=True).click()
                expect(page.locator('.msg')).to_contain_text('个人资料已更新')
                normal_token = page.evaluate("localStorage.getItem('token')")
                check('浏览器资料表单与后端持久化贯通', success('GET', '/me', normal_token)['user']['nickname'] == '浏览器资料保存')
                page.locator('.user-menu-btn').click()
                with page.expect_response(lambda response: response.url.endswith('/api/v1/auth/logout')):
                    page.locator('#account-actions').get_by_role('button', name='退出登录', exact=True).click()
                check('浏览器退出实际撤销服务端会话', request('GET', '/me', normal_token)[0] == 401)
                restricted_page = browser.new_page(viewport={'width': 1366, 'height': 900})
                restricted_page.on('pageerror', lambda failure: errors.append(str(failure)))
                forbidden_reads = []
                restricted_page.on('request', lambda operation: forbidden_reads.append(operation.url)
                    if operation.headers.get('authorization') and (
                        '/api/v1/activities' in operation.url or '/api/v1/notifications' in operation.url) else None)
                login(restricted_page, restricted_account)
                expect(restricted_page.get_by_role('heading', name='账号受限', exact=True)).to_be_visible()
                restricted_page.locator('#restricted-appeal-reason').fill('本人要求独立复核此决定')
                restricted_page.get_by_role('button', name='提交本人决定申诉', exact=True).click()
                expect(restricted_page.get_by_text('申诉已提交，可在下方查看处理状态。', exact=True)).to_be_visible()
                check('浏览器受限页可提交本人申诉并呈现状态', True)
                for width in (360, 768, 1366):
                    restricted_page.set_viewport_size({'width': width, 'height': 900})
                    restricted_page.reload()
                    expect(restricted_page.get_by_role('heading', name='账号受限', exact=True)).to_be_visible()
                    expect(restricted_page.locator('.restricted-page').get_by_role('button', name='退出登录', exact=True)).to_be_visible()
                    check(f'受限页 {width}px 无横向溢出', restricted_page.evaluate('document.documentElement.scrollWidth <= innerWidth + 1'))
                    restricted_page.screenshot(path=str(ARTIFACTS / f'restricted-{width}.png'), full_page=True)
                check('受限登录与刷新不请求大厅或通知', not forbidden_reads)
                restricted_page.get_by_role('button', name='提交恢复 / 封禁复核申请', exact=True).click()
                expect(restricted_page.get_by_role('heading', name='账号恢复申请', exact=True)).to_be_visible()
                check('受限页恢复入口可用', True)
                target_account, target, target_id = register('browserretry')
                target_activity = create_activity(target)
                block_cancellation(target_activity)
                try:
                    pending = success('POST', '/admin/users/' + target_id + '/ban', admin,
                        {'days': 1, 'reason': '浏览器失败恢复验证'}, 'browser-disposition')
                finally:
                    sql('DROP TRIGGER IF EXISTS acceptance_cancel_failure')
                admin_page = browser.new_page(viewport={'width': 1366, 'height': 900})
                admin_page.on('pageerror', lambda failure: errors.append(str(failure)))
                login(admin_page, admin_account)
                admin_page.locator('.user-menu-btn').click()
                admin_page.locator('#account-actions').get_by_role('button', name='治理工作台', exact=True).click()
                retry = admin_page.get_by_role('button', name='重试失败处置', exact=True)
                expect(retry).to_be_visible()
                admin_page.screenshot(path=str(ARTIFACTS / 'admin-recovery-1366.png'), full_page=True)
                retry.click()
                expect(admin_page.locator('.msg')).to_contain_text('失败处置已完成')
                admin_token = admin_page.evaluate("localStorage.getItem('token')")
                check('浏览器后台失败处置按钮与原决定恢复贯通',
                      success('GET', '/activities/' + target_activity, admin_token)['status'] == 'CANCELLED')
                check('浏览器无未处理 JavaScript 异常', not errors)
                browser.close()
            verify_removal()
        finally:
            preview.terminate()
            preview.wait(timeout=10)
    print('SUMMARY browser flows passed')


if __name__ == '__main__':
    main()
