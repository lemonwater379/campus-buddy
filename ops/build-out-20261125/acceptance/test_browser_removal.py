from playwright.sync_api import sync_playwright, expect

from http_contract import PASSWORD, check, register, success
from test_governance_recovery import create_activity


def main():
    account, organizer, _ = register('removebrowserorg')
    _, member, member_id = register('removebrowsermember')
    activity_id = create_activity(organizer)
    success('POST', '/activities/' + activity_id + '/signup', member, {})
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True,
            executable_path='/home/hatch/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome',
            args=['--no-sandbox'])
        try:
            page = browser.new_page(viewport={'width': 1366, 'height': 900})
            page.goto('http://127.0.0.1:4173')
            page.locator('#login-account').fill(account)
            page.locator('#login-password').fill(PASSWORD)
            page.locator('#login-submit').click()
            expect(page.locator('#mobile-nav')).to_be_visible()
            page.locator('#mobile-nav').get_by_role('button', name='我的活动', exact=True).click()
            page.get_by_role('button', name='我发布', exact=True).click()
            page.get_by_role('button', name='查看名单', exact=True).click()
            dialogs = []

            def cancel_confirmation(dialog):
                dialogs.append((dialog.type, dialog.message))
                if dialog.type == 'prompt':
                    dialog.accept('已核实不符合活动参与条件')
                else:
                    dialog.dismiss()

            page.on('dialog', cancel_confirmation)
            page.get_by_role('button', name='移出成员', exact=True).click()
            page.wait_for_timeout(700)
            check('CEM03 移出原因之后显示含影响的二次确认', len(dialogs) == 2
                  and dialogs[1][0] == 'confirm' and '名额' in dialogs[1][1]
                  and '已核实不符合活动参与条件' in dialogs[1][1])
            check('CEM03 取消二次确认不释放名额',
                  success('GET', '/activities/' + activity_id, organizer)['formal'] == 1)
            page.remove_listener('dialog', cancel_confirmation)
            page.on('dialog', lambda dialog: dialog.accept('已核实不符合活动参与条件')
                    if dialog.type == 'prompt' else dialog.accept())
            with page.expect_response(lambda response: response.url.endswith('/members/' + member_id + '/remove')):
                page.get_by_role('button', name='移出成员', exact=True).click()
            expect(page.get_by_role('tab', name='正式名单（0）', exact=True)).to_be_visible()
            check('CEM03 确认后才执行移出并释放名额',
                  success('GET', '/activities/' + activity_id, organizer)['formal'] == 0)
            page.screenshot(path='ops/build-out-20261125/evidence/removal-confirmed-1366.png', full_page=True)
        finally:
            browser.close()
    print('SUMMARY browser removal confirmation passed')


if __name__ == '__main__':
    main()
