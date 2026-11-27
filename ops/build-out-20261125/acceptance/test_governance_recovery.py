from datetime import datetime, timedelta
import uuid

from http_contract import check, register, request, success
from test_outbox_contract import sql


def create_activity(token):
    now = datetime.now()
    return success('POST', '/activities', token, {
        'title': '治理失败恢复验收', 'category': '学习组', 'description': '', 'conditions': '',
        'capacity': 2, 'location': '图书馆',
        'deadline': (now + timedelta(days=16)).isoformat(timespec='seconds'),
        'start_time': (now + timedelta(days=17)).isoformat(timespec='seconds'),
        'end_time': (now + timedelta(days=17, hours=1)).isoformat(timespec='seconds')})['id']


def block_cancellation(activity_id):
    sql("CREATE TRIGGER acceptance_cancel_failure BEFORE UPDATE ON activity FOR EACH ROW "
        f"BEGIN IF NEW.id={int(activity_id)} AND NEW.status='CANCELLED' THEN "
        "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='acceptance cancel failure'; END IF; END")


def main():
    _, admin, admin_id = register('retryadmin')
    _, owner, owner_id = register('retryowner')
    sql(f'INSERT INTO administrator(user_id,enabled) VALUES ({int(admin_id)},1)')
    activity_id = create_activity(owner)
    try:
        block_cancellation(activity_id)
        outcome = success('POST', '/admin/users/' + owner_id + '/ban', admin,
            {'days': 1, 'reason': '治理逐项失败恢复依据'}, uuid.uuid4().hex)
        check('CEM09 单步失败仍持久保存封禁与失败清单', outcome['failed_count'] == 1 and outcome['complete'] is False)
        decision_id = outcome['decision_id']
        again = success('POST', '/admin/decisions/' + decision_id + '/retry', admin, {}, uuid.uuid4().hex)
        check('CEM09 故障未解除时重试保持可见失败', again['failed_count'] == 1)
        sql('DROP TRIGGER acceptance_cancel_failure')
        recovered = success('POST', '/admin/decisions/' + decision_id + '/retry', admin, {}, uuid.uuid4().hex)
        check('CEM09 只重试失败处置并完成原活动取消', recovered['complete'] is True
            and success('GET', '/activities/' + activity_id, admin)['status'] == 'CANCELLED')
        repeated = success('POST', '/admin/decisions/' + decision_id + '/retry', admin, {}, uuid.uuid4().hex)
        check('CEM09 再次重试不会重做已完成处置', repeated['execution'] == recovered['execution'])
        check('CEM09 普通用户无治理重试权限', request('POST', '/admin/decisions/' + decision_id + '/retry', owner, {})[0] in (401, 403))
        delist_id = create_activity(admin)
        block_cancellation(delist_id)
        delisted = success('POST', '/admin/activities/' + delist_id + '/delist', admin,
            {'reason': '下架故障隔离验收'}, uuid.uuid4().hex)
        check('CEM09 取消失败不撤销已生效下架', delisted['cancel_failed'] is True)
        sql('DROP TRIGGER acceptance_cancel_failure')
        decision_id = delisted['decision_id']
        fixed = success('POST', '/admin/decisions/' + decision_id + '/retry', admin, {}, uuid.uuid4().hex)
        check('CEM09 下架取消失败可按决定重试', fixed['complete'] is True
              and success('GET', '/activities/' + delist_id, admin)['status'] == 'CANCELLED')
    finally:
        sql('DROP TRIGGER IF EXISTS acceptance_cancel_failure')
    print('SUMMARY governance failure recovery passed')


if __name__ == '__main__':
    main()
