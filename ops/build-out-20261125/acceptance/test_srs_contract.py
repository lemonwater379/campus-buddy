from datetime import datetime, timedelta
from urllib.parse import urlencode
import time

from http_contract import PASSWORD, check, register, request, success


def main():
    account, organizer, organizer_id = register('srsorg')
    _, member, member_id = register('srsmem')
    _, waiting, _ = register('srswait')
    _, outsider, _ = register('srsother')
    now = datetime.now()
    title = 'SRS逐项验收' + account
    activity = {'title': title, 'category': '学习组', 'description': '读书交流内容',
        'conditions': '', 'location': '江安校区图书馆', 'capacity': 2,
        'deadline': (now + timedelta(days=20)).isoformat(timespec='seconds'),
        'start_time': (now + timedelta(days=21)).isoformat(timespec='seconds'),
        'end_time': (now + timedelta(days=21, hours=2)).isoformat(timespec='seconds')}
    for field, value in [('capacity', 0), ('category', '篮球'), ('location', ''),
                         ('deadline', activity['end_time'])]:
        status, _ = request('POST', '/activities', organizer, {**activity, field: value})
        check('SRS-9/10/11/12 拒绝非法 ' + field, status == 400)
    created = success('POST', '/activities', organizer, activity)
    activity_id = created['id']
    path = '/activities/' + activity_id
    detail = success('GET', path, organizer)
    check('SRS-9 组织者发布不自动占位', detail['formal'] == 0)
    success('POST', path + '/signup', organizer, {})
    success('POST', path + '/signup', member, {})
    success('POST', path + '/signup', waiting, {})
    detail = success('GET', path, organizer)
    check('SRS-3/10/17 组织者自行报名占正式名额', detail['formal'] == 2 and detail['waiting'] == 1)
    public = success('GET', path, outsider)
    check('SRS-8/16 私密名单与联系方式不向其他用户输出',
          'roster' not in public and 'contact' not in public and 'messages' not in public)
    check('SRS-16 组织者可查名单', 'roster' in detail)
    success('PATCH', '/me/profile', member, {'nickname': '资料更新验证', 'contact': '本人私密联系内容'})
    profile = success('GET', '/me', member)['user']
    check('SRS-2 资料前后端持久化契约', profile['nickname'] == '资料更新验证'
          and profile['contact'] == '本人私密联系内容')
    for query, wanted in [({'q': title}, 1), ({'q': title, 'category': '羽毛球'}, 0)]:
        page = success('GET', '/activities?' + urlencode(query), member)
        check('SRS-4/6/7 搜索与类别组合 ' + str(wanted), page['total'] == wanted)
        check('A3 分页统一字段', all(field in page for field in ['items', 'page', 'pageSize', 'total']))
    for kind in ['FORMAL', 'WAITING', 'HISTORY']:
        page = success('GET', '/my?type=' + kind, member)
        check('SRS-27/28/30 我的视图 ' + kind, 'items' in page and 'total' in page)
    organized = success('GET', '/my/organized', organizer)
    check('SRS-29 我发布的按本人过滤', any(row['id'] == activity_id for row in organized['items']))
    status, _ = request('POST', path + '/edit', outsider,
                        {'expectedVersion': detail['updated_at'], 'title': title + '越权'})
    check('SRS-3/14 非组织者不能修改', status == 400)
    old_version = detail['updated_at']
    time.sleep(1.1)
    success('POST', path + '/edit', organizer, {'expectedVersion': old_version, 'title': title + '变更'})
    status, _ = request('POST', path + '/edit', organizer, {'expectedVersion': old_version, 'title': title})
    check('SRS-14/A2 编辑版本冲突', status == 409)
    until = time.time() + 6
    while True:
        notices = success('GET', '/notifications?pageSize=50', member)['items']
        if any('变更' in row['content'] or '修改' in row['content'] for row in notices) or time.time() > until:
            break
        time.sleep(.2)
    check('SRS-31/34 报名及活动变更通知可查询', len(notices) >= 2)
    success('POST', path + '/cancel', organizer,
            {'reason': '本次场地临时关闭需要取消本活动', 'confirmed': True})
    detail = success('GET', path, member)
    check('SRS-5/15 取消生命周期与详情状态', detail['status'] == 'CANCELLED')
    history = success('GET', '/my?type=HISTORY', member)
    check('SRS-30 取消后的参与保留历史', any(row['activity_id'] == activity_id for row in history['items']))
    check('SRS-4 取消活动从大厅移除',
          success('GET', '/activities?' + urlencode({'q': title}), member)['total'] == 0)
    print('SUMMARY SRS supplementary contract passed')


if __name__ == '__main__':
    main()
