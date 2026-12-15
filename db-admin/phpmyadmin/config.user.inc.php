<?php
declare(strict_types=1);

/**
 * Hardened phpMyAdmin configuration for RetailPro Cloud MySQL administration.
 * Never expose this portal to unauthenticated traffic or embed it in the Android app.
 */
$cfg['AllowArbitraryServer'] = false;
$cfg['ForceSSL'] = true;
$cfg['LoginCookieValidity'] = 1800; // 30 minutes
$cfg['ShowPhpInfo'] = false;
$cfg['ShowServerInfo'] = false;
$cfg['ShowChgPassword'] = true;
$cfg['CheckConfigurationPermissions'] = true;

$blowfish = getenv('PMA_BLOWFISH_SECRET');
if ($blowfish && strlen($blowfish) >= 32) {
    $cfg['blowfish_secret'] = $blowfish;
}

$cfg['Servers'][1]['auth_type'] = 'cookie';
$cfg['Servers'][1]['AllowNoPassword'] = false;
$cfg['Servers'][1]['AllowRoot'] = false; // Use dedicated DBA/admin MySQL account instead of root
$cfg['Servers'][1]['only_db'] = ['retailpro_db'];
$cfg['Servers'][1]['ssl'] = true;
$cfg['Servers'][1]['ssl_verify'] = true;
if (file_exists('/etc/ssl/certs/retailpro-db-ca.pem')) {
    $cfg['Servers'][1]['ssl_ca'] = '/etc/ssl/certs/retailpro-db-ca.pem';
}
