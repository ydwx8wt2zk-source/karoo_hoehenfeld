<?php /* sperre.php · Version 1 · 30.12.2026 09:19 */
declare(strict_types=1);

// PIN-Sperre der Website wie die Bildschirmsperre im Intranet. Der PIN-Hash kommt bei der Übertragung aus dem Secret KAROO_PIN
// nach privat/pin.txt (außerhalb des öffentlichen Ordners). Entsperrt bleibt ein Browser 30 Tage, nach 5 Fehlversuchen in
// 15 Minuten ist für diese Adresse 15 Minuten Pause.
final class Sperre
{
	private const COOKIE = 'karoo_zugang';
	private const TAGE = 30;
	private const VERSUCHE = 5;
	private const FENSTER = 15 * 60;

	private const TYPEN = [
		'html' => 'text/html; charset=utf-8', 'css' => 'text/css; charset=utf-8', 'js' => 'text/javascript; charset=utf-8',
		'json' => 'application/json; charset=utf-8', 'svg' => 'image/svg+xml', 'webp' => 'image/webp', 'png' => 'image/png',
		'woff2' => 'font/woff2', 'pdf' => 'application/pdf', 'txt' => 'text/plain; charset=utf-8',
	];

	private string $hash = '';
	private string $fehler = '';

	public function __construct(private string $ordner, private int $jetzt)
	{
		$this->hash = trim((string)@file_get_contents($ordner . '/pin.txt'));
	}

	// Gültiges Cookie? Es ist an den PIN-Hash gebunden: eine neue PIN sperrt alle Browser wieder.
	public function offen(): bool
	{
		[$bis, $zeichen] = array_pad(explode('.', (string)($_COOKIE[self::COOKIE] ?? ''), 2), 2, '');
		return $this->hash !== '' && ctype_digit($bis) && (int)$bis > $this->jetzt && hash_equals($this->zeichen($bis), $zeichen);
	}

	public function anmelden(string $pin): void
	{
		$versuche = $this->versuche();
		if (count($versuche) >= self::VERSUCHE) {
			$this->fehler = 'Zu viele Versuche. Bitte in 15 Minuten noch einmal.';
			return;
		}
		if ($this->hash !== '' && password_verify(trim($pin), $this->hash)) {
			$bis = (string)($this->jetzt + self::TAGE * 86400);
			setcookie(self::COOKIE, $bis . '.' . $this->zeichen($bis), ['expires' => (int)$bis, 'path' => '/', 'secure' => true, 'httponly' => true, 'samesite' => 'Lax']);
			header('Location: /', true, 303);
			exit;
		}
		$versuche[] = $this->jetzt;
		$this->versucheSpeichern($versuche);
		$this->fehler = 'Die PIN stimmt nicht.';
	}

	public function zeigen(): never
	{
		http_response_code($this->hash === '' ? 503 : 401);
		header('Content-Type: text/html; charset=utf-8');
		header('Cache-Control: no-store');
		header('X-Content-Type-Options: nosniff');
		header('X-Robots-Tag: noindex');
		$hinweis = $this->hash === '' ? 'Die Sperre ist noch nicht eingerichtet.' : $this->fehler;
		$seite = (string)file_get_contents(__DIR__ . '/sperre.html');
		echo str_replace('{{hinweis}}', htmlspecialchars($hinweis, ENT_QUOTES), $seite);
		exit;
	}

	// Liefert eine Datei aus dem öffentlichen Ordner aus, nie PHP- oder Steuerdateien
	public static function datei(string $datei, ?string $wurzel = null): never
	{
		$echt = realpath($datei);
		$basis = realpath($wurzel ?? __DIR__);
		$endung = strtolower(pathinfo((string)$echt, PATHINFO_EXTENSION));
		if ($echt === false || $basis === false || !str_starts_with($echt, $basis . DIRECTORY_SEPARATOR) || !is_file($echt) || !isset(self::TYPEN[$endung]) || str_starts_with(basename($echt), '.')) {
			http_response_code(404);
			header('Content-Type: text/plain; charset=utf-8');
			echo 'Nicht gefunden.';
			exit;
		}
		header('Content-Type: ' . self::TYPEN[$endung]);
		header('X-Content-Type-Options: nosniff');
		header('Cache-Control: ' . ($endung === 'html' ? 'no-cache' : 'private, max-age=3600'));
		header('Content-Length: ' . filesize($echt));
		if (($_SERVER['REQUEST_METHOD'] ?? 'GET') !== 'HEAD') {
			readfile($echt);
		}
		exit;
	}

	private function zeichen(string $bis): string
	{
		return hash_hmac('sha256', $bis . '|' . $this->hash, $this->schluessel());
	}

	// Geheimer Schlüssel für die Cookies, entsteht beim ersten Aufruf
	private function schluessel(): string
	{
		$datei = $this->ordner . '/schluessel.txt';
		$schluessel = trim((string)@file_get_contents($datei));
		if (strlen($schluessel) < 64 && is_dir($this->ordner)) {
			$schluessel = bin2hex(random_bytes(32));
			@file_put_contents($datei, $schluessel, LOCK_EX);
			@chmod($datei, 0600);
		}
		return $schluessel;
	}

	private function versuche(): array
	{
		$alle = json_decode((string)@file_get_contents($this->ordner . '/versuche.json'), true);
		$liste = is_array($alle) ? ($alle[$this->kennung()] ?? []) : [];
		return array_values(array_filter($liste, fn($zeit): bool => is_int($zeit) && $zeit > $this->jetzt - self::FENSTER));
	}

	private function versucheSpeichern(array $versuche): void
	{
		$datei = $this->ordner . '/versuche.json';
		$alle = json_decode((string)@file_get_contents($datei), true);
		$alle = is_array($alle) ? $alle : [];
		$alle[$this->kennung()] = $versuche;
		// Alte Einträge fallen weg, damit die Datei klein bleibt
		$alle = array_filter($alle, fn($liste): bool => is_array($liste) && max($liste ?: [0]) > $this->jetzt - self::FENSTER);
		@file_put_contents($datei, json_encode($alle), LOCK_EX);
	}

	// Adresse nur als Prüfsumme speichern
	private function kennung(): string
	{
		return substr(hash('sha256', (string)($_SERVER['REMOTE_ADDR'] ?? '')), 0, 16);
	}
}
