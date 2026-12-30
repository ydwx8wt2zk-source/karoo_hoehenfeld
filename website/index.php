<?php /* index.php · Version 2 · 21.12.2026 13:18 */
declare(strict_types=1);

// Im Browser zeigt die Adresse die Webseite der KarooApp
if (in_array($_SERVER['REQUEST_METHOD'] ?? '', ['GET', 'HEAD'], true)) {
	header('Content-Type: text/html; charset=utf-8');
	header('Cache-Control: no-cache');
	header('X-Content-Type-Options: nosniff');
	header('Referrer-Policy: strict-origin-when-cross-origin');
	if (($_SERVER['REQUEST_METHOD'] ?? '') === 'GET') {
		readfile(__DIR__ . '/seite.html');
	}
	exit;
}

// Nachrichten zwischen Mitfahrern mit der KarooApp. Wer den Gruppencode kennt, gehört dazu.
require __DIR__ . '/gruppe.php';

header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');

function antworten(int $status, array $daten): void
{
	http_response_code($status);
	echo json_encode($daten, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
	exit;
}

if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
	antworten(405, ['fehler' => 'Nur für die KarooApp.']);
}

$eingabe = json_decode((string)file_get_contents('php://input', false, null, 0, 4096), true);
if (!is_array($eingabe)) {
	antworten(400, ['fehler' => 'Anfrage nicht lesbar.']);
}

try {
	// Die Daten liegen neben dem öffentlichen Ordner und sind über das Web nicht erreichbar
	$gruppe = new Gruppe(getenv('KAROO_DATEN') ?: dirname(__DIR__) . '/karoo-daten', time());
	antworten(200, $gruppe->bearbeiten($eingabe));
} catch (InvalidArgumentException $fehler) {
	antworten(400, ['fehler' => $fehler->getMessage()]);
} catch (Throwable $fehler) {
	error_log('KarooApp: ' . $fehler->getMessage());
	antworten(500, ['fehler' => 'Serverfehler.']);
}
