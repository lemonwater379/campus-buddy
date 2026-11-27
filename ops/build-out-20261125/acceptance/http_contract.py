import json
import os
import secrets
import urllib.error
import urllib.request
import uuid

BASE = os.environ.get('BASE_URL', 'http://127.0.0.1:8082') + '/api/v1'
PASSWORD = secrets.token_hex(8) + 'A1'


def request(method, path, token=None, body=None, key=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if key:
        headers['Idempotency-Key'] = key
    operation = urllib.request.Request(BASE + path, method=method, headers=headers,
        data=None if body is None else json.dumps(body).encode())
    try:
        response = urllib.request.urlopen(operation, timeout=20)
    except urllib.error.HTTPError as failure:
        response = failure
    with response:
        return response.code, json.load(response)


def success(method, path, token=None, body=None, key=None):
    status, envelope = request(method, path, token, body, key)
    assert status == 200 and envelope.get('success') is True, (
        method, path, status, envelope.get('code'), envelope.get('message'))
    assert envelope.get('serverTime') and envelope.get('traceId')
    return envelope['data']


def register(prefix):
    account = prefix + uuid.uuid4().hex[:10]
    success('POST', '/register', body={'account': account, 'password': PASSWORD})
    session = success('POST', '/login', body={'account': account, 'password': PASSWORD})
    return account, session['token'], session['user']['id']


def check(name, condition):
    assert condition, name
    print('PASS - ' + name, flush=True)
