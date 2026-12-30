<?php /* gruppe.php · Version 2 · 30.12.2026 09:19 */
declare(strict_types=1);

// Verwaltet je Gruppe eine kleine Datei mit Mitgliedern und Nachrichten
final class Gruppe
{
	private const ARTEN = ['verloren', 'sturz', 'langsamer', 'hunger', 'klo', 'gut'];
	private const AUFBEWAHREN = 6 * 3600;
	private const AKTIV = 10 * 60;
	private const ZUSTELLEN = 60 * 60;
	private const MAX_NACHRICHTEN = 60;
	private const MAX_JE_STUNDE = 40;
	private const MAX_MITGLIEDER = 40;
	private const MAX_GRUPPEN = 500;

	private string $ordner;
	private int $jetzt;

	public function __construct(string $ordner, int $jetzt)
	{
		$this->ordner = $ordner;
		$this->jetzt = $jetzt;
		if (!is_dir($ordner) && !mkdir($ordner, 0700, true) && !is_dir($ordner)) {
			throw new RuntimeException('Datenordner fehlt.');
		}
	}

	public function bearbeiten(array $eingabe): array
	{
		$code = strtoupper(trim((string)($eingabe['code'] ?? '')));
		$geraet = (string)($eingabe['geraet'] ?? '');
		$name = trim((string)preg_replace('/[\x00-\x1F\x7F]+/u', ' ', (string)($eingabe['name'] ?? '')));
		if (!preg_match('/^[A-Z0-9]{6,12}$/', $code)) {
			throw new InvalidArgumentException('Der Gruppencode braucht 6 bis 12 Buchstaben oder Ziffern.');
		}
		if (!preg_match('/^[a-f0-9]{16,64}$/', $geraet)) {
			throw new InvalidArgumentException('Gerätekennung fehlt.');
		}
		if ($name === '' || mb_strlen($name) > 20) {
			throw new InvalidArgumentException('Der Name braucht 1 bis 20 Zeichen.');
		}

		return $this->mitDatei($code, function (array &$daten) use ($eingabe, $geraet, $name): array {
			if (!isset($daten['mitglieder'][$geraet]) && count($daten['mitglieder']) >= self::MAX_MITGLIEDER) {
				throw new InvalidArgumentException('Die Gruppe ist voll.');
			}
			$daten['mitglieder'][$geraet] = ['name' => $name, 'zeit' => $this->jetzt];
			$gesendet = null;
			if (($eingabe['aktion'] ?? '') === 'senden') {
				$gesendet = $this->senden($daten, $eingabe, $geraet, $name);
			}
			return $this->abholen($daten, (int)($eingabe['seit'] ?? 0), $geraet, $name) + ['gesendet' => $gesendet];
		});
	}

	private function senden(array &$daten, array $eingabe, string $geraet, string $name): int
	{
		$art = (string)($eingabe['art'] ?? '');
		if (!in_array($art, self::ARTEN, true)) {
			throw new InvalidArgumentException('Unbekannte Nachricht.');
		}
		$eigene = array_filter($daten['nachrichten'], fn(array $n): bool => $n['geraet'] === $geraet && $n['zeit'] > $this->jetzt - 3600);
		if ($art !== 'sturz' && count($eigene) >= self::MAX_JE_STUNDE) {
			throw new InvalidArgumentException('Zu viele Nachrichten.');
		}
		$ort = null;
		if (is_numeric($eingabe['lat'] ?? null) && is_numeric($eingabe['lng'] ?? null) && abs((float)$eingabe['lat']) <= 90 && abs((float)$eingabe['lng']) <= 180) {
			$ort = [round((float)$eingabe['lat'], 5), round((float)$eingabe['lng'], 5)];
		}
		$id = ++$daten['letzte'];
		$daten['nachrichten'][] = ['id' => $id, 'geraet' => $geraet, 'name' => $name, 'art' => $art, 'ort' => $ort, 'zeit' => $this->jetzt, 'angekommen' => []];
		$daten['nachrichten'] = array_slice($daten['nachrichten'], -self::MAX_NACHRICHTEN);
		return $id;
	}

	private function abholen(array &$daten, int $seit, string $geraet, string $name): array
	{
		$neu = [];
		$eigene = [];
		foreach ($daten['nachrichten'] as &$nachricht) {
			$alter = $this->jetzt - $nachricht['zeit'];
			if ($alter > self::ZUSTELLEN) {
				continue;
			}
			if ($nachricht['geraet'] === $geraet) {
				$eigene[] = ['id' => $nachricht['id'], 'art' => $nachricht['art'], 'angekommen' => array_values($nachricht['angekommen'])];
			} elseif ($nachricht['id'] > $seit) {
				$nachricht['angekommen'][$geraet] = $name;
				$neu[] = ['id' => $nachricht['id'], 'name' => $nachricht['name'], 'art' => $nachricht['art'], 'lat' => $nachricht['ort'][0] ?? null, 'lng' => $nachricht['ort'][1] ?? null, 'alter' => $alter];
			}
		}
		unset($nachricht);
		$andere = array_filter($daten['mitglieder'], fn(array $m, string $id): bool => $id !== $geraet && $m['zeit'] > $this->jetzt - self::AKTIV, ARRAY_FILTER_USE_BOTH);
		return ['letzte' => $daten['letzte'], 'nachrichten' => $neu, 'eigene' => $eigene, 'mitglieder' => array_values(array_column($andere, 'name'))];
	}

	// Liest, ändert und schreibt die Datei unter einer Sperre
	private function mitDatei(string $code, callable $aufgabe): array
	{
		$pfad = $this->ordner . '/' . hash('sha256', $code) . '.json';
		if (!is_file($pfad)) {
			$this->aufraeumen();
		}
		$datei = fopen($pfad, 'c+');
		if ($datei === false || !flock($datei, LOCK_EX)) {
			throw new RuntimeException('Datei nicht verfügbar.');
		}
		try {
			$daten = json_decode((string)stream_get_contents($datei), true);
			if (!is_array($daten)) {
				// Die Zählung beginnt mit der Uhrzeit, damit alte Stände der Geräte nie größer sind
				$daten = ['letzte' => $this->jetzt, 'mitglieder' => [], 'nachrichten' => []];
			}
			$grenze = $this->jetzt - self::AUFBEWAHREN;
			$daten['nachrichten'] = array_values(array_filter($daten['nachrichten'], fn(array $n): bool => $n['zeit'] > $grenze));
			$daten['mitglieder'] = array_filter($daten['mitglieder'], fn(array $m): bool => $m['zeit'] > $grenze);
			$antwort = $aufgabe($daten);
			$text = json_encode($daten, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
			rewind($datei);
			ftruncate($datei, 0);
			fwrite($datei, $text);
			fflush($datei);
			return $antwort;
		} finally {
			flock($datei, LOCK_UN);
			fclose($datei);
		}
	}

	// Alte Gruppen löschen und die Zahl begrenzen, bevor eine neue entsteht
	private function aufraeumen(): void
	{
		$dateien = glob($this->ordner . '/*.json') ?: [];
		$aktiv = 0;
		foreach ($dateien as $datei) {
			if ((int)@filemtime($datei) < $this->jetzt - self::AUFBEWAHREN) {
				@unlink($datei);
			} else {
				$aktiv++;
			}
		}
		if ($aktiv >= self::MAX_GRUPPEN) {
			throw new InvalidArgumentException('Zurzeit sind zu viele Gruppen aktiv.');
		}
	}
}

// Beantwortet eine Anfrage der App als JSON und beendet das Skript
function gruppeAntworten(): never
{
	header('Content-Type: application/json; charset=utf-8');
	header('Cache-Control: no-store');
	header('X-Content-Type-Options: nosniff');
	$antworten = static function (int $status, array $daten): never {
		http_response_code($status);
		echo json_encode($daten, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
		exit;
	};
	$eingabe = json_decode((string)file_get_contents('php://input', false, null, 0, 4096), true);
	if (!is_array($eingabe)) {
		$antworten(400, ['fehler' => 'Anfrage nicht lesbar.']);
	}
	try {
		// Die Daten liegen neben dem öffentlichen Ordner und sind über das Web nicht erreichbar
		$gruppe = new Gruppe(getenv('KAROO_DATEN') ?: dirname(__DIR__) . '/karoo-daten', time());
		$antworten(200, $gruppe->bearbeiten($eingabe));
	} catch (InvalidArgumentException $fehler) {
		$antworten(400, ['fehler' => $fehler->getMessage()]);
	} catch (Throwable $fehler) {
		error_log('KarooApp: ' . $fehler->getMessage());
		$antworten(500, ['fehler' => 'Serverfehler.']);
	}
}
