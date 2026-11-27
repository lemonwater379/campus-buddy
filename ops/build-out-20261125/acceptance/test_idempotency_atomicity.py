from datetime import datetime, timedelta
import os
import subprocess

from http_contract import check, register, request, success


def sql(statement):
    if statement.startswith('CREATE TRIGGER'):
        statement = 'DELIMITER //\n' + statement + '//\nDELIMITER ;\n'
    subprocess.run(['/home/hatch/workspace/.portable/mysql-8.0.28/bin/mysql',
                    '--socket=' + os.environ['MYSQL_SOCKET'], '-u', 'root',
                    'campus_buddy', '-e', statement], check=True, capture_output=True)


def main():
    _, token, _ = register('atomicreceipt')
    now = datetime.now()
    body = {'title': '幂等回执回滚验证', 'category': '学习组', 'description': '',
            'conditions': '', 'capacity': 2, 'location': '图书馆',
            'deadline': (now + timedelta(days=25)).isoformat(timespec='seconds'),
            'start_time': (now + timedelta(days=26)).isoformat(timespec='seconds'),
            'end_time': (now + timedelta(days=26, hours=1)).isoformat(timespec='seconds')}
    key = 'acceptance-atomic-receipt'
    sql("CREATE TRIGGER acceptance_receipt_failure BEFORE UPDATE ON command_receipts FOR EACH ROW "
        "BEGIN IF NEW.idem_key='acceptance-atomic-receipt' THEN "
        "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='acceptance receipt failure'; END IF; END")
    try:
        status, _ = request('POST', '/activities', token, body, key)
        check('A2 回执写失败返回失败', status >= 500)
        organized = success('GET', '/my/organized', token)
        check('A2 回执写失败业务必须同时回滚', organized['total'] == 0)
    finally:
        sql('DROP TRIGGER IF EXISTS acceptance_receipt_failure')
    created = success('POST', '/activities', token, body, key)
    replay = success('POST', '/activities', token, body, key)
    check('A2 失败后原键可重试且重放同一对象', created['id'] == replay['id'])
    check('A2 失败重试后恰好一个业务对象', success('GET', '/my/organized', token)['total'] == 1)
    path = '/activities/' + created['id']
    status, error = request('POST', path + '/edit', token,
                           {'expectedVersion': '1970-01-01T00:00:00', 'title': '过时修改'}, 'failed-version')
    check('A2 带幂等键的事务冲突仍为409', status == 409 and error['code'] == 'CONFLICT')
    version = success('GET', path, token)['activity_version']
    success('POST', path + '/edit', token,
            {'expectedVersion': version, 'title': '原键纠正后修改'}, 'failed-version')
    check('A2 失败业务不留下不可重试的占位', success('GET', path, token)['title'] == '原键纠正后修改')
    print('SUMMARY idempotency atomicity passed')


if __name__ == '__main__':
    main()
