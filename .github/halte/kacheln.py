# Datei: kacheln.py
# Version: 1.0.0
# Geändert: 19.12.2026 20:06
# Zerlegt die Orte aus OpenStreetMap in kleine Dateien, je 0,1 Grad Breite und 0,2 Grad Länge
import json
import math
import os
import sys
from collections import Counter, defaultdict

CAFE, BAECKER, WASSER, FRIEDHOF, WC, MARKT = 'CBWFTM'
AMENITY = {'cafe': CAFE, 'ice_cream': CAFE, 'drinking_water': WASSER, 'toilets': WC, 'grave_yard': FRIEDHOF}
SHOP = {'bakery': BAECKER, 'pastry': BAECKER, 'supermarket': MARKT, 'convenience': MARKT}


def sauber(text):
	return ' '.join((text or '').replace('|', '/').split())


def mitte(geometrie):
	if geometrie['type'] == 'Point':
		return geometrie['coordinates']
	ringe = [geometrie['coordinates'][0]] if geometrie['type'] == 'Polygon' else [teil[0] for teil in geometrie['coordinates']]
	punkte = [punkt for ring in ringe for punkt in ring]
	return [(min(p[i] for p in punkte) + max(p[i] for p in punkte)) / 2 for i in (0, 1)]


def sorte(tags):
	if tags.get('landuse') == 'cemetery':
		return FRIEDHOF
	return AMENITY.get(tags.get('amenity')) or SHOP.get(tags.get('shop'))


def main(ziel, quellen):
	kacheln = defaultdict(dict)
	zahl = Counter()
	for quelle in quellen:
		with open(quelle, encoding='utf-8') as datei:
			for zeile in datei:
				zeile = zeile.strip('\x1e\n\r ')
				if not zeile:
					continue
				ort = json.loads(zeile)
				tags = ort['properties']
				art = sorte(tags)
				if art is None or tags.get('access') in ('private', 'no') or (art in (WC, WASSER) and tags.get('access') == 'customers'):
					continue
				lng, lat = mitte(ort['geometry'])
				name = sauber(tags.get('name'))
				# Mehrere Kabinen oder doppelt erfasste Orte an derselben Stelle zählen einmal
				schluessel = (art, name, round(lat, 3), round(lng, 3))
				kachel = kacheln[(math.floor(lat * 10), math.floor(lng * 5))]
				zeiten = sauber(tags.get('opening_hours'))
				if schluessel in kachel and not zeiten:
					continue
				zahl[art] += schluessel not in kachel
				kachel[schluessel] = f'{art}|{lat:.5f}|{lng:.5f}|{name}|{zeiten}'
	groesste = 0
	for (breite, laenge), orte in kacheln.items():
		os.makedirs(f'{ziel}/{breite}', exist_ok=True)
		text = '\n'.join(sorted(orte.values())) + '\n'
		groesste = max(groesste, len(text.encode()))
		with open(f'{ziel}/{breite}/{laenge}.txt', 'w', encoding='utf-8') as datei:
			datei.write(text)
	print(len(kacheln), 'Dateien, größte', groesste, 'Bytes', dict(zahl))
	# Lieber die alten Daten behalten als halbe veröffentlichen
	if sum(zahl.values()) < 50_000:
		sys.exit('Zu wenige Orte')


main(sys.argv[1], sys.argv[2:])
