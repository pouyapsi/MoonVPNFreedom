"""Do not equate installer exit zero with a working, correctly owned bot."""
import json
import urllib.request
from common import BOT, Failure, identity, require, run, telegram

PHP_CHECK = r'''
$expected = json_decode(stream_get_contents(STDIN), true);
require '/var/www/html/mirzaprobotconfig/config.php';
$valid = hash_equals($APIKEY, $expected['token']) &&
    (string)$adminnumber === $expected['admin'] &&
    $domainhosts === $expected['domain'] && $usernamebot === $expected['bot'];
$tables = $pdo->query('SHOW TABLES')->fetchAll(PDO::FETCH_COLUMN);
echo json_encode(['ok' => $valid && count($tables) > 0]);
'''


def verify(data):
    name = identity(data)
    require((BOT / 'config.php').is_file() and (BOT / 'index.php').is_file(), 'BOT_FILES')
    require(not (BOT / 'install').exists(), 'WEB_INSTALLER_PRESENT')
    require(run(['systemctl', 'is-active', '--quiet', 'apache2']).returncode == 0, 'APACHE_INACTIVE')
    require(run(['systemctl', 'is-active', '--quiet', 'mysql']).returncode == 0, 'MYSQL_INACTIVE')
    require(run(['systemctl', 'is-active', '--quiet', 'cron']).returncode == 0, 'CRON_INACTIVE')
    check = run(['php', '-r', PHP_CHECK], input=json.dumps({**data, 'bot': name}))
    try:
        require(check.returncode == 0 and json.loads(check.stdout).get('ok') is True, 'ADMIN_CONFIG')
    except ValueError:
        raise Failure('ADMIN_CONFIG') from None
    try:
        url = 'https://' + data['domain'] + '/'
        with urllib.request.urlopen(url, timeout=20) as response:
            require(response.status == 200 and response.url.startswith(url), 'HTTPS_FAILED')
    except OSError:
        raise Failure('HTTPS_FAILED') from None
    webhook = telegram(data, 'getWebhookInfo')
    require(webhook.get('url') == url + 'index.php', 'WEBHOOK_MISMATCH')
    require(not webhook.get('has_custom_certificate'), 'WEBHOOK_CERTIFICATE')
    require(int(webhook.get('last_error_date', 0)) < int(data.get('started', 0)), 'WEBHOOK_DELIVERY')
    return {'state': 'complete', 'bot': name, 'admin': data['admin'], 'domain': data['domain']}
