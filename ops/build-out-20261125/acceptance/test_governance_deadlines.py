from datetime import datetime, timedelta
import time

from http_contract import check, register, success
from test_outbox_contract import sql


def workday(start, count):
    while count:
        start += timedelta(days=1)
        if start.weekday() < 5:
            count -= 1
    return start


def main():
    _, admin, admin_id = register('deadlineadmin')
    _, applicant, _ = register('deadlineapplicant')
    _, _, target_id = register('deadlinetarget')
    sql(f'INSERT INTO administrator(user_id,enabled) VALUES ({int(admin_id)},1)')
    complaint = success('POST', '/complaints', applicant,
                        {'subject_user_id': target_id, 'category': '其他', 'reason': '期限验收案件'})
    sql(f"UPDATE complaint SET submitted_at='2026-11-20 12:00:00' WHERE id={int(complaint['id'])}")
    detail = success('GET', '/complaints/' + complaint['id'], applicant)
    start = datetime.fromisoformat(detail['submitted_at'])
    check('CEM09 受理2工作日及处理5工作日跳过周末',
          datetime.fromisoformat(detail['accept_deadline_at']) == workday(start, 2)
          and datetime.fromisoformat(detail['handle_deadline_at']) == workday(start, 5))
    extended = success('POST', '/admin/deadline-extensions', admin,
                       {'kind': 'COMPLAINT', 'target_id': complaint['id'],
                        'reason': '等待补充材料', 'extend_workdays': 2})
    check('CEM09 延期按累计工作日计算',
          datetime.fromisoformat(extended['handle_deadline_at']) == workday(start, 7))
    detail = success('GET', '/complaints/' + complaint['id'], applicant)
    check('CEM09 延期记录与原因可追溯', detail['extended_workdays'] == 2
          and any(item['reason'] == '等待补充材料' for item in detail['extensions']))
    until = time.time() + 6
    while time.time() < until:
        notifications = success('GET', '/notifications', applicant)['items']
        if any('延期' in row['content'] for row in notifications):
            break
        time.sleep(.2)
    check('CEM09 延期通知申请人', any('延期' in row['content'] for row in notifications))
    sql(f"UPDATE complaint SET submitted_at='2026-10-01 12:00:00' WHERE id={int(complaint['id'])}")
    check('CEM09 逾期只标记不自动处置',
          success('GET', '/complaints/' + complaint['id'], applicant)['overdue'] is True
          and sql(f"SELECT state FROM complaint WHERE id={int(complaint['id'])}") == 'PENDING')
    success('POST', '/admin/users/' + target_id + '/ban', admin,
            {'days': 1, 'reason': '到期封禁复核验收'})
    sql(f"UPDATE user_ban SET expires_at='2026-11-20 12:00:00' WHERE user_id={int(target_id)}")
    expired = success('GET', '/admin/bans?expired_only=true', admin)['items']
    row = next(item for item in expired if item['user_id'] == target_id)
    check('CEM09 到期封禁进入复核且1工作日时限可见', row['expired'] is True and row['overdue'] is True
          and datetime.fromisoformat(row['review_deadline_at']) == datetime(2026, 11, 23, 12))
    check('CEM09 到期不静默解封或延长',
          sql(f'SELECT lifted_at IS NULL FROM user_ban WHERE user_id={int(target_id)}') == '1'
          and success('GET', '/admin/overview', admin)['bans_expired_pending'] >= 1)
    check('CEM09 延期治理审计保留执行者', sql(
          f"SELECT COUNT(*) FROM governance_action WHERE actor_id={int(admin_id)} "
          f"AND action='DEADLINE_EXTEND' AND target_id={int(complaint['id'])}") == '1')
    print('SUMMARY governance deadlines passed')


if __name__ == '__main__':
    main()
