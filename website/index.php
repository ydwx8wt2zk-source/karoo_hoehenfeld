<?php /* index.php · Version 3 · 30.12.2026 09:19 */
declare(strict_types=1);

// Nachrichten zwischen Mitfahrern: Die App schickt JSON per POST und braucht keine PIN.
$methode = $_SERVER['REQUEST_METHOD'] ?? 'GET';
$art = strtolower((string)($_SERVER['CONTENT_TYPE'] ?? ''));
if ($methode === 'POST' && str_starts_with($art, 'application/json')) {
	require __DIR__ . '/gruppe.php';
	gruppeAntworten();
}

// Alles andere liegt hinter der PIN-Sperre, nur Impressum und Datenschutz sind immer frei.
require __DIR__ . '/sperre.php';
$sperre = new Sperre(dirname(__DIR__) . '/privat', time());
$pfad = trim((string)parse_url((string)($_SERVER['REQUEST_URI'] ?? '/'), PHP_URL_PATH), '/');

if (in_array($pfad, ['impressum', 'datenschutz'], true)) {
	Sperre::datei(__DIR__ . '/' . $pfad . '.html');
}
if ($methode === 'POST' && isset($_POST['pin'])) {
	$sperre->anmelden((string)$_POST['pin']);
}
if (!$sperre->offen()) {
	$sperre->zeigen();
}
Sperre::datei($pfad === '' ? __DIR__ . '/seite.html' : __DIR__ . '/' . $pfad, __DIR__);
