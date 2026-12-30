/* karoo.js · Version 6 · 29.12.2026 21:14 */
(() => {
	'use strict';

	const ICONS = 'assets/img/icons.svg#';
	const BREITE = 480;
	const HOEHE = 726;
	const REPO = 'https://api.github.com/repos/ydwx8wt2zk-source/karoo_hoehenfeld/releases/latest';

	const icon = (name) => `<svg class="i"><use href="${ICONS}${name}"></use></svg>`;
	const schutz = (text) => String(text).replace(/[&<>"']/g, (z) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[z]));

	// Bereiche weich einblenden, sobald sie ins Bild kommen
	function einblenden() {
		const teile = document.querySelectorAll('.einblenden');
		if (!('IntersectionObserver' in window)) {
			teile.forEach((t) => t.classList.add('sichtbar'));
			return;
		}
		const beobachter = new IntersectionObserver((eintraege) => {
			eintraege.forEach((e) => {
				if (!e.isIntersecting) return;
				e.target.classList.add('sichtbar');
				beobachter.unobserve(e.target);
			});
		}, { rootMargin: '0px 0px -8% 0px' });
		teile.forEach((t) => beobachter.observe(t));
	}

	// Licht folgt der Maus auf den Kacheln
	function kachelLicht() {
		document.querySelectorAll('.kachel').forEach((k) => {
			k.addEventListener('pointermove', (e) => {
				const r = k.getBoundingClientRect();
				k.style.setProperty('--mx', `${e.clientX - r.left}px`);
				k.style.setProperty('--my', `${e.clientY - r.top}px`);
			});
		});
	}

	// Neueste Version von GitHub, ohne sie bleibt der feste Text stehen
	async function version() {
		try {
			const antwort = await fetch(REPO, { headers: { Accept: 'application/vnd.github+json' } });
			if (!antwort.ok) return;
			const daten = await antwort.json();
			const nummer = (daten.tag_name || '').replace(/^v/, '');
			const datum = daten.published_at ? new Date(daten.published_at).toLocaleDateString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric' }) : '';
			document.querySelectorAll('[data-version]').forEach((e) => { e.textContent = `Version ${nummer}`; });
			const stand = document.querySelector('[data-stand]');
			if (stand && datum) stand.textContent = `Version ${nummer} vom ${datum} · kostenlos · ohne Konto · Open Source`;
		} catch (e) {
			// Ohne Netz zu GitHub reicht der Link auf die neueste Version
		}
	}

	async function laden(pfad) {
		const antwort = await fetch(pfad, { cache: 'no-cache' });
		if (!antwort.ok) throw new Error(pfad);
		return antwort.json();
	}

	function neuigkeiten(daten) {
		const ziel = document.querySelector('[data-neuigkeiten]');
		if (!ziel) return;
		ziel.innerHTML = daten.versionen.map((v, i) => `
			<li class="einblenden">
				<h3>Version ${schutz(v.version)}${v.datum ? ` <small>${schutz(v.datum)}</small>` : ''}${i === 0 ? ' <span class="neu">neu</span>' : ''}</h3>
				<ul>${v.punkte.map((p) => `<li>${schutz(p)}</li>`).join('')}</ul>
			</li>`).join('');
		einblenden();
	}

	// Die interaktive Anleitung: Ansicht wählen, Punkt antippen, Feld erklärt bekommen
	function anleitung(daten) {
		const tabs = document.querySelector('[data-tabs]');
		const flaeche = document.querySelector('[data-flaeche]');
		const bild = document.querySelector('[data-bild]');
		const liste = document.querySelector('[data-liste]');
		const feld = (n) => document.querySelector(`[data-${n}]`);
		if (!tabs || !flaeche) return;
		let ansicht = daten.screens[0];
		const simulator = simulatorEinrichten();
		let aktiv = 0;

		tabs.innerHTML = daten.screens.map((s, i) => `
			<button class="tab" type="button" role="tab" id="tab-${s.id}" aria-selected="${i === 0}" tabindex="${i === 0 ? 0 : -1}" data-ansicht="${s.id}">${icon(s.icon)}<span>${schutz(s.titel)}</span></button>`).join('');

		function zeigen(nummer) {
			const punkte = ansicht.punkte;
			aktiv = (nummer + punkte.length) % punkte.length;
			const p = punkte[aktiv];
			feld('nummer').textContent = aktiv + 1;
			feld('titel').textContent = p.titel;
			feld('text').textContent = p.text;
			feld('zaehler').textContent = `${aktiv + 1} von ${punkte.length}`;
			flaeche.querySelectorAll('.punkt').forEach((b, i) => b.classList.toggle('aktiv', i === aktiv));
			liste.querySelectorAll('button').forEach((b, i) => b.classList.toggle('aktiv', i === aktiv));
			const karte = feld('karte');
			karte.animate([{ opacity: .4, transform: 'translateY(6px)' }, { opacity: 1, transform: 'none' }], { duration: 260, easing: 'ease-out' });
		}

		function wechseln(id) {
			const neu = daten.screens.find((s) => s.id === id);
			if (!neu) return;
			const tauschen = () => {
				ansicht = neu;
				tabs.querySelectorAll('.tab').forEach((t) => {
					const an = t.dataset.ansicht === id;
					t.setAttribute('aria-selected', an);
					t.tabIndex = an ? 0 : -1;
				});
				feld('einleitung').textContent = neu.text;
				simulator.zeigen(Boolean(neu.sim));
				if (neu.sim) return;
				bild.src = neu.bild;
				bild.alt = neu.titel;
				flaeche.querySelectorAll('.punkt').forEach((b) => b.remove());
				neu.punkte.forEach((p, i) => {
					const knopf = document.createElement('button');
					knopf.type = 'button';
					knopf.className = 'punkt';
					knopf.style.left = `${p.x / BREITE * 100}%`;
					knopf.style.top = `${p.y / HOEHE * 100}%`;
					knopf.style.width = `${p.b / BREITE * 100}%`;
					knopf.style.height = `${p.h / HOEHE * 100}%`;
					knopf.setAttribute('aria-label', `${i + 1}: ${p.titel}`);
					knopf.innerHTML = `<span>${i + 1}</span>`;
					knopf.addEventListener('click', () => zeigen(i));
					flaeche.appendChild(knopf);
				});
				liste.innerHTML = neu.punkte.map((p, i) => `<li><button type="button" data-feld="${i}"><b>${i + 1}</b>${schutz(p.titel)}</button></li>`).join('');
				zeigen(0);
			};
			// Moderne Browser blenden weich über
			if (document.startViewTransition) document.startViewTransition(tauschen);
			else tauschen();
		}

		tabs.addEventListener('click', (e) => {
			const t = e.target.closest('.tab');
			if (t) wechseln(t.dataset.ansicht);
		});
		tabs.addEventListener('keydown', (e) => {
			if (!['ArrowLeft', 'ArrowRight'].includes(e.key)) return;
			const alle = [...tabs.querySelectorAll('.tab')];
			const jetzt = alle.findIndex((t) => t.getAttribute('aria-selected') === 'true');
			const ziel = alle[(jetzt + (e.key === 'ArrowRight' ? 1 : -1) + alle.length) % alle.length];
			ziel.focus();
			wechseln(ziel.dataset.ansicht);
		});
		liste.addEventListener('click', (e) => {
			const b = e.target.closest('[data-feld]');
			if (b) zeigen(Number(b.dataset.feld));
		});
		feld('weiter').addEventListener('click', () => zeigen(aktiv + 1));
		feld('zurueck').addEventListener('click', () => zeigen(aktiv - 1));
		document.addEventListener('keydown', (e) => {
			const bereich = document.getElementById('anleitung').getBoundingClientRect();
			if (bereich.top > innerHeight * .6 || bereich.bottom < innerHeight * .3) return;
			if (e.target.closest('.tabs')) return;
			if (e.key === 'ArrowDown' || e.key === 'ArrowRight') {
				e.preventDefault();
				zeigen(aktiv + 1);
			} else if (e.key === 'ArrowUp' || e.key === 'ArrowLeft') {
				e.preventDefault();
				zeigen(aktiv - 1);
			}
		});
		wechseln(ansicht.id);
	}

	// Der nachgebaute Karoo mit Schiebern und Tippen wie auf dem Gerät
	function simulatorEinrichten() {
		const S = window.KarooSimulator;
		const leinwand = document.querySelector('[data-sim]');
		const feld = document.querySelector('[data-sim-feld]');
		const lehre = document.querySelector('.lehre');
		if (!S || !leinwand || !feld) return { zeigen: () => {} };
		const ctx = leinwand.getContext('2d');
		const werte = Object.fromEntries(S.REGLER.map((r) => [r.id, r.wert]));
		const NEBEN = { watt: ['NP', 'Max', ''], kadenz: ['Ø', 'Max', ''], puls: ['Ø', 'Max', ''] };
		const zustand = {
			seite: 'komplett', nacht: false, offen: null, radar: null, licht: 'Auto', pause: '11:01', quittiert: 0, bergAus: false,
			modus: { watt: 0, kadenz: 0, puls: 0 },
			get bergMoeglich() { return werte.steigung >= 4; },
			get berg() { return werte.steigung >= 4 && !this.bergAus; },
			nebenWatt: (w) => klein('watt', Math.round(w.watt * 1.07), Math.round(w.watt * 1.9)),
			nebenKadenz: (w) => klein('kadenz', 84, Math.max(104, w.kadenz)),
			nebenPuls: (w) => klein('puls', 131, Math.max(171, w.puls))
		};
		function klein(feldname, schnitt, maximum) {
			const art = NEBEN[feldname][zustand.modus[feldname]];
			return art ? `${art} ${art === 'Max' ? maximum : schnitt}` : '';
		}
		// Während der Fahrt schwanken die Werte leicht um die eingestellten Schieber
		const fahrt = { an: true, zeit: 9023, km: 0, schwank: { tempo: 0, wind: 0, kadenz: 0, watt: 0, puls: 0, steigung: 0 } };
		const wackeln = (alt, weite, zug = 0.35) => alt * (1 - zug) + (Math.random() * 2 - 1) * weite * zug * 2.2;
		function angezeigt() {
			const a = { ...werte, fahrzeit: fahrt.zeit };
			if (!fahrt.an) return a;
			const sw = fahrt.schwank;
			a.tempo = Math.max(0, werte.tempo + (werte.tempo > 0 ? sw.tempo : 0));
			a.wind = Math.round(werte.wind + sw.wind);
			a.kadenz = werte.kadenz > 0 ? Math.max(0, Math.round(werte.kadenz + sw.kadenz)) : 0;
			a.watt = werte.watt > 0 ? Math.max(0, Math.round(werte.watt + sw.watt)) : 0;
			a.puls = Math.round(werte.puls + sw.puls);
			a.steigung = werte.steigung + sw.steigung;
			a.strecke = werte.strecke + fahrt.km;
			return a;
		}
		setInterval(() => {
			if (!fahrt.an || feld.hidden) return;
			const sw = fahrt.schwank;
			sw.tempo = wackeln(sw.tempo, 0.8);
			sw.wind = wackeln(sw.wind, 1.5, 0.2);
			sw.kadenz = wackeln(sw.kadenz, 3);
			sw.watt = wackeln(sw.watt, werte.watt * 0.08 + 4);
			sw.puls = wackeln(sw.puls, 1.5, 0.15);
			sw.steigung = wackeln(sw.steigung, 0.25, 0.2);
			fahrt.zeit += 1;
			fahrt.km += Math.max(0, werte.tempo) / 3600;
			zeichnen();
		}, 1000);

		// Ein Auto kommt von hinten, fährt vorbei, danach kurz „Auto vorbei“
		let auto = null;
		function radarTesten() {
			const schnell = Math.random() < 0.5;
			auto = { start: performance.now(), meter: 140, kmh: schnell ? 38 + Math.random() * 15 : 12 + Math.random() * 10 };
			auto.schnell = auto.kmh > 25;
			sagen(auto.schnell ? 'Schnelles Auto von hinten: der Balken wird rot, das Rücklicht geht bei Auto an.' : 'Auto von hinten: der Balken wird gelb, das Rücklicht geht bei Auto an.');
			requestAnimationFrame(radarSchritt);
		}
		function radarSchritt(jetzt) {
			if (!auto) return;
			const sekunden = (jetzt - auto.start) / 1000;
			auto.meter = 140 - auto.kmh / 3.6 * sekunden;
			if (auto.meter > 0) {
				zustand.radar = { meter: auto.meter, sekunden: auto.meter / (auto.kmh / 3.6), kmh: auto.kmh, schnell: auto.schnell };
			} else if (auto.meter > -auto.kmh / 3.6 * 3) {
				zustand.radar = { vorbei: true };
			} else {
				zustand.radar = null;
				auto = null;
				sagen('Das Auto ist vorbei. Der Balken verschwindet und das Rücklicht geht bei Auto nach etwa 8 Sekunden aus.');
			}
			S.zeichnen(ctx, angezeigt(), zustand);
			if (auto) requestAnimationFrame(radarSchritt);
		}
		const knoepfe = document.querySelector('[data-fahrknoepfe]');
		knoepfe.querySelector('[data-radar]').addEventListener('click', radarTesten);
		const fahrtKnopf = knoepfe.querySelector('[data-fahrt]');
		fahrtKnopf.addEventListener('click', () => {
			fahrt.an = !fahrt.an;
			fahrtKnopf.setAttribute('aria-pressed', String(fahrt.an));
			fahrtKnopf.innerHTML = fahrt.an ? `${icon('player-pause')}<span>Fahrt anhalten</span>` : `${icon('player-play')}<span>Fahrt starten</span>`;
			zeichnen();
		});

		let geplant = false;
		const zeichnen = () => {
			if (geplant) return;
			geplant = true;
			requestAnimationFrame(() => {
				geplant = false;
				S.zeichnen(ctx, angezeigt(), zustand);
			});
		};
		S.neu = zeichnen;
		S.iconsLaden(ICONS.replace('#', '')).then(zeichnen).catch(() => {});
		// Die Zahlenschrift kommt nach, danach neu zeichnen. Trendpfeil und Zeigerspur brauchen eine laufende Uhr.
		if (document.fonts) document.fonts.load('700 40px KarooZahlen').then(zeichnen).catch(() => {});
		setInterval(() => { if (!document.hidden) zeichnen(); }, 1000);

		const regler = feld.querySelector('[data-regler]');
		regler.innerHTML = S.REGLER.map((r) => `
			<label class="regler__zeile">
				<span class="regler__name">${schutz(r.name)}<b data-anzeige="${r.id}">${schutz(r.text(r.wert))}</b></span>
				<span class="regler__bahn">
					<input type="range" min="${r.min}" max="${r.max}" step="${r.schritt}" value="${r.wert}" data-wert="${r.id}">
					${(r.marken || []).map((m) => `<i class="marke" style="--pos:${(m.w - r.min) / (r.max - r.min)};--farbe:${m.farbe}" title="${schutz(`${r.text(m.w)}: ${m.name}`)}"></i>`).join('')}
				</span>
			</label>`).join('');
		const tipp = feld.querySelector('[data-sim-tipp]');
		const sagen = (t) => {
			tipp.innerHTML = `${icon('hand-finger')} ${schutz(t)}`;
		};
		function setzen(id, wert, still) {
			const r = S.REGLER.find((x) => x.id === id);
			werte[id] = Number(wert);
			const eingabe = regler.querySelector(`[data-wert="${id}"]`);
			if (eingabe && eingabe.value !== String(wert)) eingabe.value = wert;
			const anzeige = regler.querySelector(`[data-anzeige="${id}"]`);
			if (anzeige) anzeige.textContent = r.text(werte[id]);
			if (eingabe) eingabe.style.setProperty('--stand', `${(werte[id] - r.min) / (r.max - r.min) * 100}%`);
			// Akkus zeigt die Geräteseite, alles andere die Komplettseite
			if (!still) seite(r.geraete ? 'geraete' : 'komplett');
			if (id === 'steigung' && werte.steigung < 4) zustand.bergAus = false;
			zeichnen();
		}
		regler.addEventListener('input', (e) => {
			const id = e.target.dataset.wert;
			if (id) setzen(id, e.target.value);
		});
		S.REGLER.forEach((r) => setzen(r.id, r.wert, true));

		const szenen = feld.querySelector('[data-szenen]');
		szenen.innerHTML = Object.entries(S.SZENEN).map(([id, sz]) => `<button class="szene" type="button" data-szene="${id}">${icon(sz.icon)}<span>${schutz(sz.name)}</span></button>`).join('')
			+ `<button class="szene" type="button" data-szene="zufall">${icon('dice-5')}<span>Zufall</span></button>`;
		szenen.addEventListener('click', (e) => {
			const b = e.target.closest('[data-szene]');
			if (!b) return;
			const sz = S.SZENEN[b.dataset.szene];
			const neu = sz ? sz.werte : Object.fromEntries(S.REGLER.filter((r) => !r.geraete).map((r) => [r.id, Math.round((r.min + Math.random() * (r.max - r.min)) / r.schritt) * r.schritt]));
			zustand.offen = null;
			Object.entries(neu).forEach(([id, v]) => setzen(id, Number(v.toFixed(1)), true));
			seite('komplett');
		});

		const seiten = feld.querySelector('[data-sim-seiten]');
		function seite(name) {
			zustand.seite = name;
			seiten.querySelectorAll('.tab').forEach((t) => t.setAttribute('aria-selected', String(t.dataset.seite === name)));
			zeichnen();
		}
		seiten.addEventListener('click', (e) => {
			const t = e.target.closest('[data-seite]');
			if (t) seite(t.dataset.seite);
		});
		feld.querySelector('[data-sim-nacht]').addEventListener('change', (e) => {
			zustand.nacht = e.target.checked;
			zeichnen();
		});

		// Tippen aufs Display wie auf dem Karoo
		leinwand.addEventListener('click', (e) => {
			const r = leinwand.getBoundingClientRect();
			const x = (e.clientX - r.left) / r.width * S.B;
			const y = (e.clientY - r.top) / r.height * S.H;
			if (zustand.offen === 'licht' && y > 274) {
				const wahl = ['Auto', 'An', 'Aus'][Math.floor((y - 274) / 130)];
				if (wahl) {
					zustand.licht = wahl;
					sagen(`Rücklicht: ${wahl}.`);
				}
				zustand.offen = null;
				zeichnen();
				return;
			}
			const ziel = S.treffer(x, y, zustand);
			switch (ziel) {
				case 'zu':
					zustand.offen = null;
					sagen('Schnellzugriff geschlossen. Nach 15 Sekunden schließt er auch von selbst.');
					break;
				case 'schnell':
					zustand.offen = 'schnell';
					sagen('Der Schnellzugriff ist offen. Tippen schließt ihn wieder.');
					break;
				case 'watt':
				case 'kadenz':
				case 'puls': {
					zustand.modus[ziel] = (zustand.modus[ziel] + 1) % 3;
					const art = ['Durchschnitt', 'Maximum', 'aus'][zustand.modus[ziel]];
					sagen(`${{ watt: 'Leistung', kadenz: 'Kadenz', puls: 'Puls' }[ziel]}: kleiner Wert jetzt ${art}.`);
					break;
				}
				case 'berg':
					zustand.bergAus = !zustand.bergAus;
					sagen(zustand.bergAus ? 'Zurück zu Strecke und Schnitt. Beim nächsten Anstieg kommt die Bergansicht wieder.' : 'Bergansicht wieder an.');
					break;
				case 'essen':
					zustand.quittiert = Date.now();
					zustand.pause = '45:00';
					sagen('Pause bestätigt, der Timer startet neu.');
					setTimeout(zeichnen, 4100);
					break;
				case 'licht':
					zustand.offen = 'licht';
					sagen('Wähle Auto, An oder Aus.');
					break;
				case 'geraete':
					sagen('Die Geräteseite zeigt fast leere Akkus groß oben. Stell einen Akku unter 25 %.');
					break;
				default:
					break;
			}
			zeichnen();
		});
		setInterval(zeichnen, 30000);

		return {
			zeigen(an) {
				lehre.classList.toggle('lehre--sim', an);
				leinwand.hidden = !an;
				feld.hidden = !an;
				document.querySelector('[data-karte]').hidden = an;
				document.querySelector('[data-liste]').hidden = an;
				document.querySelector('[data-flaeche]').hidden = an;
				knoepfe.hidden = !an;
				if (an) zeichnen();
			}
		};
	}

	// Der Karoo in echter Größe: 103 mm hoch, das Bild mit Rand 104,5 mm
	const HOEHE_MM = 104.5;
	const SPEICHER = 'karoo-px-pro-mm';
	function geschaetzt() {
		const dpr = window.devicePixelRatio || 1;
		const kurz = Math.min(screen.width, screen.height);
		if (matchMedia('(pointer: coarse)').matches) return kurz >= 600 ? 5.2 : 6.2;
		return dpr >= 2 ? 4.6 : 4.0;
	}
	// Ohne Browserspeicher gilt die Einstellung bis zum Neuladen
	let gemerkt = null;
	function pxProMm() {
		try {
			const wert = Number(localStorage.getItem(SPEICHER));
			if (wert > 1 && wert < 12) return { wert, genau: true };
		} catch (e) {
			// Dann zählt der gemerkte Wert
		}
		if (gemerkt) return { wert: gemerkt, genau: true };
		return { wert: geschaetzt(), genau: false };
	}
	function merken(wert) {
		gemerkt = wert;
		try {
			if (wert) localStorage.setItem(SPEICHER, String(wert));
			else localStorage.removeItem(SPEICHER);
		} catch (e) {
			// Nur bis zum Neuladen
		}
	}
	function echteGroesse(probe) {
		const { wert, genau } = probe ? { wert: probe, genau: true } : pxProMm();
		const hoehe = HOEHE_MM * wert;
		let anteil = 1;
		document.querySelectorAll('[data-echt]').forEach((g) => {
			// Die Anleitung darf die ganze Breite nutzen, auf dem Handy bis an den Rand
			const lehre = g.closest('.lehre');
			const platz = Math.min(lehre ? lehre.clientWidth : (g.parentElement.clientWidth || innerWidth), innerWidth - 4);
			const breite = hoehe * 510 / 830;
			const faktor = Math.min(1, platz / breite, lehre ? (innerHeight - 90) / hoehe : 1);
			g.style.width = `${breite * faktor}px`;
			if (g.classList.contains('geraet--lehre')) anteil = faktor;
		});
		const hinweis = document.querySelector('[data-massstab]');
		if (hinweis) {
			const prozent = Math.round(anteil * 100);
			hinweis.textContent = prozent < 99 ? `Verkleinert auf ${prozent} %` : genau ? 'Echte Größe' : 'Etwa echte Größe';
		}
	}
	function massEinrichten() {
		const dialog = document.querySelector('[data-mass]');
		const knopf = document.querySelector('[data-mass-oeffnen]');
		if (!dialog || !knopf) return;
		const karte = dialog.querySelector('[data-mass-karte]');
		const regler = dialog.querySelector('[data-mass-regler]');
		// Die Karte steht hochkant, so passt sie auch auf ein Handy
		const setzen = (v) => {
			karte.style.width = `${53.98 * v}px`;
			karte.style.height = `${85.6 * v}px`;
			echteGroesse(v);
		};
		knopf.addEventListener('click', () => {
			regler.value = pxProMm().wert;
			setzen(Number(regler.value));
			dialog.showModal();
		});
		regler.addEventListener('input', () => setzen(Number(regler.value)));
		dialog.querySelector('[data-mass-fertig]').addEventListener('click', () => {
			merken(Number(regler.value));
			dialog.close();
			echteGroesse();
		});
		dialog.querySelector('[data-mass-zurueck]').addEventListener('click', () => {
			merken(null);
			regler.value = geschaetzt();
			setzen(Number(regler.value));
		});
		// Nur ein Klick neben das Fenster schließt es, nicht das Loslassen des Schiebers auf dem Rand
		dialog.addEventListener('click', (e) => {
			const r = dialog.getBoundingClientRect();
			const daneben = e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
			if (e.target === dialog && daneben && e.detail > 0) dialog.close();
		});
		// Abbrechen stellt die bisherige Größe wieder her
		dialog.addEventListener('close', () => echteGroesse());
	}

	document.addEventListener('DOMContentLoaded', () => {
		echteGroesse();
		massEinrichten();
		addEventListener('resize', echteGroesse);
		einblenden();
		kachelLicht();
		version();
		laden('assets/data/screens.json').then(anleitung).catch(() => {});
		laden('assets/data/neuigkeiten.json').then(neuigkeiten).catch(() => {});
	});
})();
