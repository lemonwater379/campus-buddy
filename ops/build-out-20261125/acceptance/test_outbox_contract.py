from datetime import datetime, timedelta
import os
import subprocess
import time

from http_contract import check, register, success


def sql(statement):
    if statement.startswith('CREATE TRIGGER'):
        statement = 'DELIMITER //\n' + statement + '//\nDELIMITER ;\n'
    result = subprocess.run(['/home/hatch/workspace/.portable/mysql-8.0.28/bin/mysql',
        '--socket=' + os.environ['MYSQL_SOCKET'], '-u', 'root', '-N', '-B', 'campus_buddy',
        '-e', statement], check=True, capture_output=True, text=True)
    return result.stdout.strip()


def wait_until(query, expected, timeout=15):
    until = time.time() + timeout
    while time.time() < until:
        value = sql(query)
        if value == expected:
            return value
        time.sleep(0.2)
    raise AssertionError('outbox condition did not settle: ' + query)


def main():
    _, organizer, _ = register('outboxorg')
    _, member, user_id = register('outboxmember')
    now = datetime.now()
    activity = success('POST', '/activities', organizer, {
        'title': '通知首发时钟验证', 'category': '学习组', 'description': '', 'conditions': '',
        'capacity': 2, 'location': '图书馆',
        'deadline': (now + timedelta(days=10)).isoformat(timespec='seconds'),
        'start_time': (now + timedelta(days=11)).isoformat(timespec='seconds'),
        'end_time': (now + timedelta(days=11, hours=1)).isoformat(timespec='seconds')})
    activity_id = int(activity['id'])
    success('POST', f'/activities/{activity_id}/signup', member, {})
    participation_id = sql(f'SELECT id FROM participation WHERE activity_id={activity_id} AND user_id={int(user_id)}')
    sql(f"INSERT INTO attendance(participation_id,activity_id,user_id) VALUES ({participation_id},{activity_id},{int(user_id)})")
    attendance_id = int(sql(f'SELECT id FROM attendance WHERE participation_id={participation_id}'))
    event_key = f'notify:attendance:{attendance_id}:v2'
    try:
        sql("CREATE TRIGGER acceptance_hold_publication BEFORE INSERT ON notification FOR EACH ROW "
            f"BEGIN IF NEW.event_key='{event_key}' THEN SET NEW.publish_at=NOW()+INTERVAL 1 DAY; END IF; END")
        sql(f"UPDATE activity SET deadline=NOW()-INTERVAL 3 SECOND,start_time=NOW()-INTERVAL 2 SECOND,"
            f"end_time=NOW()-INTERVAL 1 SECOND,status='ENDED' WHERE id={activity_id}")
        success('PUT', f'/activities/{activity_id}/attendance/{user_id}', organizer,
                {'result': 'EXEMPT', 'evidence': '隔离测试事实依据'})
        revision_id = int(sql(f'SELECT id FROM attendance_revision WHERE attendance_id={attendance_id} AND version=2'))
        check('CEM07 结果通知尚未发布时不提前起算申诉期', sql(
            f'SELECT available_at IS NULL AND appeal_until IS NULL FROM attendance_revision WHERE id={revision_id}') == '1')
        sql(f"UPDATE attendance SET finalized_at=NOW()-INTERVAL 8 DAY WHERE id={attendance_id}")
        check('CEM10 未发布结果即使早已定版也不结算', success('GET', '/me/credit', member)['entries']['total'] == 0)
        sql("CREATE TRIGGER acceptance_clock_failure BEFORE UPDATE ON attendance_revision FOR EACH ROW "
            f"BEGIN IF NEW.id={revision_id} AND NEW.available_at IS NOT NULL THEN "
            "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='acceptance clock failure'; END IF; END")
        sql(f"UPDATE notification SET publish_at=NOW() WHERE event_key='{event_key}'")
        sibling = 'acceptance-sibling-' + str(attendance_id)
        sql(f"INSERT INTO notification(user_id,type,content,event_key,status,publish_at) "
            f"VALUES ({int(user_id)},'变更','隔离通知验证','{sibling}','PENDING',NOW())")
        wait_until(f"SELECT retry_count>0 AND next_retry_at>NOW() AND status='PENDING' "
                   f"AND available_at IS NULL FROM notification WHERE event_key='{event_key}'", '1')
        check('CEM07 发布与救济时钟同事务回滚并持久退避', True)
        wait_until(f"SELECT status FROM notification WHERE event_key='{sibling}'", 'PUBLISHED')
        check('CEM07 单条故障不阻断正常通知', True)
        sql('DROP TRIGGER acceptance_clock_failure')
        wait_until(f"SELECT status FROM notification WHERE event_key='{event_key}'", 'PUBLISHED')
        check('CEM07 重试成功时同步写入首次可查询与截止', sql(
            f"SELECT n.available_at=r.available_at AND TIMESTAMPDIFF(MINUTE,r.available_at,r.appeal_until)="
            f"{int(os.environ.get('CREDIT_APPEAL_MINUTES', '1'))} FROM notification n JOIN attendance_revision r "
            f"ON r.id=n.attendance_revision_id WHERE n.event_key='{event_key}'") == '1')
        first_window = sql(f'SELECT CONCAT(available_at,appeal_until) FROM attendance_revision WHERE id={revision_id}')
        sql(f"UPDATE notification SET status='PENDING',publish_at=NOW() WHERE event_key='{event_key}'")
        wait_until(f"SELECT status FROM notification WHERE event_key='{event_key}'", 'PUBLISHED')
        check('CEM07 重复发布不延长申诉期', sql(
            f'SELECT CONCAT(available_at,appeal_until) FROM attendance_revision WHERE id={revision_id}') == first_window)
        check('CEM10 首发后申诉期内仍不结算', success('GET', '/me/credit', member)['entries']['total'] == 0)
        sql(f'UPDATE attendance_revision SET appeal_until=NOW()-INTERVAL 1 SECOND WHERE id={revision_id}')
        until = time.time() + 12
        while time.time() < until and success('GET', '/me/credit', member)['entries']['total'] == 0:
            time.sleep(0.3)
        check('CEM10 首发申诉期届满才结算', success('GET', '/me/credit', member)['entries']['total'] == 1)
        check('CEM07 重试不重做业务/通知', sql(f"SELECT COUNT(*) FROM notification WHERE event_key='{event_key}'") == '1')
    finally:
        sql('DROP TRIGGER IF EXISTS acceptance_hold_publication')
        sql('DROP TRIGGER IF EXISTS acceptance_clock_failure')
        sql(f"UPDATE notification SET publish_at=NOW() WHERE event_key='{event_key}'")
    print('SUMMARY outbox publication clock passed')


if __name__ == '__main__':
    main()
