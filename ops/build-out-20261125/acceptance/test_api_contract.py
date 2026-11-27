from datetime import datetime, timedelta
import time
import uuid

from http_contract import check, register, request, success
from test_outbox_contract import sql


def envelope_valid(envelope):
    return (all(field in envelope for field in
                ('success', 'code', 'message', 'msg', 'data', 'serverTime', 'traceId'))
            and envelope['message'] == envelope['msg']
            and datetime.fromisoformat(envelope['serverTime']).utcoffset() == timedelta(hours=8)
            and bool(envelope['traceId']))


def identities_valid(value):
    if isinstance(value, dict):
        for field, item in value.items():
            if (field == 'id' or field.endswith(('_id', 'Id'))
                    or field in ('actor_id', 'decided_by', 'handled_by', 'reviewed_by')):
                if item is not None and not (isinstance(item, str) and item.isdecimal()):
                    return False
            if not identities_valid(item):
                return False
    elif isinstance(value, list):
        return all(identities_valid(item) for item in value)
    return True


def main():
    _, organizer, _ = register('contractorg')
    _, member, member_id = register('contractmember')
    _, outsider, _ = register('contractother')
    now = datetime.now()
    activity = {'title': 'API公共契约验收', 'category': '学习组', 'description': '',
                'conditions': '', 'location': '图书馆', 'capacity': 3,
                'deadline': (now + timedelta(days=30)).isoformat(timespec='seconds'),
                'start_time': (now + timedelta(days=31)).isoformat(timespec='seconds'),
                'end_time': (now + timedelta(days=31, hours=1)).isoformat(timespec='seconds')}
    key = uuid.uuid4().hex
    status, first = request('POST', '/activities', organizer, activity, key)
    check('6.12 前缀与成功响应体含上海偏移和追踪标识', status == 200 and envelope_valid(first))
    activity_id = first['data']['id']
    path = '/activities/' + activity_id
    replay_status, replay = request('POST', '/activities', organizer, activity, key)
    check('6.12 相同幂等键重放原结果', replay_status == 200 and first == replay)
    status, conflict = request('POST', '/activities', organizer,
                               {**activity, 'title': '不同请求'}, key)
    check('6.12 同键异内容返回409及完整错误体',
          status == 409 and conflict['code'] == 'IDEMPOTENCY_CONFLICT' and envelope_valid(conflict))
    status, validation = request('POST', '/activities', organizer, {**activity, 'capacity': 0})
    check('6.12 字段错误包含fieldErrors与完整响应体', status == 400
          and 'capacity' in validation['data']['fieldErrors'] and envelope_valid(validation))
    status, unauthorized = request('GET', '/me')
    check('6.12 未登录错误含时间和追踪标识', status == 401 and envelope_valid(unauthorized))
    success('POST', path + '/signup', member, {}, uuid.uuid4().hex)
    detail = success('GET', path, organizer)
    for label, page in [('大厅', success('GET', '/activities?page=1&pageSize=2', member)),
                        ('我的', success('GET', '/my?type=FORMAL&page=1&pageSize=2', member)),
                        ('我发布', success('GET', '/my/organized?page=1&pageSize=2', organizer)),
                        ('通知', success('GET', '/notifications?page=1&pageSize=2', member)),
                        ('名单', detail['roster'])]:
        check('6.12 ' + label + '分页字段与数值口径',
              all(field in page for field in ('items', 'page', 'pageSize', 'total'))
              and isinstance(page['total'], int) and isinstance(page['page'], int)
              and identities_valid(page))
    snapshot = sql(f'SELECT COUNT(*) FROM participation_events WHERE activity_id={int(activity_id)}')
    success('GET', path, member)
    success('GET', path, organizer)
    check('6.12 GET查询不改变参与事实', snapshot == sql(
        f'SELECT COUNT(*) FROM participation_events WHERE activity_id={int(activity_id)}'))
    time.sleep(1.1)
    success('POST', path + '/edit', organizer,
            {'expectedVersion': detail['updated_at'], 'title': '契约活动已更新'}, uuid.uuid4().hex)
    status, stale = request('POST', path + '/edit', organizer,
                            {'expectedVersion': detail['updated_at'], 'title': '过时更新'}, uuid.uuid4().hex)
    check('6.12 过期版本返回409且不覆盖', status == 409 and stale['code'] == 'CONFLICT'
          and success('GET', path, organizer)['title'] == '契约活动已更新')
    second = success('POST', '/activities', organizer, {**activity, 'title': '冲突活动'}, uuid.uuid4().hex)
    second_path = '/activities/' + second['id']
    status, conflict = request('POST', second_path + '/signup', member, {})
    check('CEM04 重叠时段首次报名要求确认', status == 409 and bool(conflict['data']['conflicts']))
    confirmed = success('POST', second_path + '/signup', member, {'confirmConflict': True})
    check('CEM04 确认冲突后允许报名', confirmed['my_status'] == 'FORMAL')
    adjacent = {**activity, 'title': '首尾相接活动', 'start_time': activity['end_time'],
                'end_time': (now + timedelta(days=31, hours=2)).isoformat(timespec='seconds')}
    adjacent_id = success('POST', '/activities', organizer, adjacent)['id']
    check('CEM04 首尾相接无需冲突确认', success('POST', '/activities/' + adjacent_id + '/signup',
          member, {})['my_status'] == 'FORMAL')
    remove_path = path + '/members/' + member_id + '/remove'
    status, _ = request('POST', remove_path, outsider, {'reason': '他人不能移出'})
    check('CEM03 非组织者无移出权限', status == 400)
    status, missing = request('POST', remove_path, organizer, {})
    check('CEM03 移出必须有依据', status == 400 and 'reason' in missing['data']['fieldErrors'])
    success('POST', remove_path, organizer, {'reason': '已核实报名不符合活动参与条件'}, uuid.uuid4().hex)
    check('CEM03 移出释放名额并留决定与审计', success('GET', path, organizer)['formal'] == 0
          and sql(f"SELECT COUNT(*) FROM governance_action g JOIN governance_decision d "
                  f"ON d.id=g.decision_id WHERE g.action='MEMBER_REMOVED' "
                  f"AND d.activity_id={int(activity_id)}") == '1')
    status, _ = request('POST', path + '/signup', member, {})
    check('CEM03 被移出者不能立即重新报名', status == 400)
    large_id = '9007199254740993'
    large = success('POST', '/activities', organizer, {**activity, 'title': '大编号精度验证'})
    columns = 'organizer_id,title,category,description,conditions,location,capacity,deadline,start_time,end_time,status'
    sql(f'INSERT INTO activity(id,{columns}) SELECT {large_id},{columns} '
        f'FROM activity WHERE id={int(large["id"])}')
    large_detail = success('GET', '/activities/' + large_id, organizer)
    check('6.12 实库大于JS安全整数的ID原样十进制字符串',
          large_detail['id'] == large_id and identities_valid(large_detail))
    print('SUMMARY API contract and CEM03/CEM04 passed')


if __name__ == '__main__':
    main()
