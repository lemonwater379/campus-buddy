import uuid

from http_contract import PASSWORD, check, register, request, success
from test_outbox_contract import sql


def main():
    _, admin, admin_id = register('reliefadmin')
    account, old_token, user_id = register('restricted')
    other_account, other_old, other_id = register('reliefother')
    for identity in (admin_id, user_id):
        sql(f'INSERT INTO administrator(user_id,enabled) VALUES ({int(identity)},1)')
    complaint = success('POST', '/complaints', other_old,
        {'subject_user_id': admin_id, 'category': '其他', 'reason': '仅供隔离权限验收'})
    storage_key = 'acceptance-' + uuid.uuid4().hex
    sql(f"INSERT INTO evidence_file(owner_id,complaint_id,storage_key,original_name,mime_type,size_bytes,sha256) "
        f"VALUES ({int(other_id)},{int(complaint['id'])},'{storage_key}','fixture.png','image/png',1,UNHEX(REPEAT('00',32)))")
    evidence_id = sql(f"SELECT id FROM evidence_file WHERE storage_key='{storage_key}'")
    ban = success('POST', f'/admin/users/{user_id}/ban', admin,
        {'days': 1, 'reason': '受限会话验收依据'})
    check('受限前旧会话立即撤销', request('GET', '/me', old_token)[0] == 401)
    login = success('POST', '/login', body={'account': account, 'password': PASSWORD})
    token = login['token']
    check('正确凭据取得受限会话', login['user']['restricted'] is True)
    for method in ('GET', 'POST', 'PUT', 'PATCH', 'DELETE'):
        for path in ('/activities', '/activities/1', '/activities/1/signup', '/my',
                     '/admin/users', '/admin/activities', '/me/profile', '/notifications'):
            status, envelope = request(method, path, token, {} if method != 'GET' else None)
            assert status == 403 and envelope['code'] == 'ACCOUNT_RESTRICTED', (method, path, status)
    check('受限会话五种方法均不能进入普通或后台业务', True)
    own = success('GET', '/me/restrictions', token)
    check('只读取本人封禁与原决定', str(own['decision']['id']) == ban['decision_id']
          and str(own['decision']['subject_user_id']) == user_id)
    appeal = success('POST', '/appeals', token,
        {'decision_id': ban['decision_id'], 'reason': '请求独立复核此决定'})
    check('受限会话可提交与查看本人申诉', success('GET', '/appeals/' + appeal['id'], token)['id'] == appeal['id'])
    other_ban = success('POST', f'/admin/users/{other_id}/ban', admin,
        {'days': 1, 'reason': '另一个独立决定'})
    other = success('POST', '/login', body={'account': other_account, 'password': PASSWORD})['token']
    other_appeal = success('POST', '/appeals', other,
        {'decision_id': other_ban['decision_id'], 'reason': '另一个独立申诉'})
    for path in ('/appeals/' + other_appeal['id'], '/complaints/' + complaint['id']):
        check('受限管理员不可越权读取 ' + path.split('/')[1], request('GET', path, token)[0] == 400)
    check('受限管理员不可越权下载他人证据', request('GET', '/evidence/' + evidence_id, token)[0] == 403)
    check('受限会话不可伪造他人申诉', request('POST', '/appeals', token,
        {'decision_id': other_ban['decision_id'], 'reason': '越权尝试'})[0] == 400)
    relief = success('POST', '/recovery', token,
        {'account': account, 'request_type': 2, 'reason': '已有申诉的复核入口'})
    check('救济入口复用已有案件', relief.get('duplicate') is True)
    success('POST', '/auth/logout', token, {})
    check('受限会话也可服务端登出', request('GET', '/me', token)[0] == 401)
    success('POST', f'/admin/users/{user_id}/unban', admin, {'reason': '隔离验收解除'})
    restored = success('POST', '/login', body={'account': account, 'password': PASSWORD})
    check('解封后重新登录恢复普通能力', restored['user']['restricted'] is False
          and request('GET', '/activities', restored['token'])[0] == 200)
    print('SUMMARY restricted session passed')


if __name__ == '__main__':
    main()
