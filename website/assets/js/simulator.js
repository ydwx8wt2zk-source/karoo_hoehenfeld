/* simulator.js · Version 4 · 29.12.2026 21:13 */
// Zeichnet die Komplettseite und die Geräteseite der KarooApp im Browser nach, damit man Werte ausprobieren kann.
// Nachbau mit den Farben und Schwellen der App, nicht pixelgleich.
window.KarooSimulator = (() => {
	'use strict';

	const B = 480;
	const H = 800;
	const OBEN = 74;
	const FTP = 250;
	const HFMAX = 185;
	const GESAMT = 78.4;

	const F = {
		gruen: '#1B9A4A', gut: '#15803D', orange: '#F5A307', rot: '#D62839', blau: '#1D5FBF',
		gelb: '#FFD21F', steigGruen: '#15803D', steigOrange: '#F58A07', steigRot: '#C62828',
		windOrange: '#C2620A', windGrau: '#50606E', licht: '#C98A00'
	};
	// Nachts dunkelgrau statt schwarz, wie in der App
	const NACHT = '#212021';
	const ZONEN = ['#9A9A9A', '#2F6FD6', '#1B9A4A', '#F5A307', '#F0642A', '#D62839', '#8A3FC4'];

	// Marken auf den Schiebern: ab hier ändert sich auf dem Display sichtbar etwas
	const ZONEN_WATT = [0.55, 0.75, 0.9, 1.05, 1.2, 1.5].map((a, i) => ({ w: Math.round(FTP * a), farbe: ZONEN[i + 1], name: `Leistungszone ${i + 2}` }));
	const ZONEN_PULS = [0.6, 0.7, 0.8, 0.9].map((a, i) => ({ w: Math.round(HFMAX * a), farbe: ZONEN[i + 2], name: `Pulszone ${i + 2}` }));
	const AKKU = [{ w: 10, farbe: '#C62828', name: 'Leer' }, { w: 25, farbe: '#F5A307', name: 'Tief, rückt nach oben' }, { w: 50, farbe: '#15803D', name: 'Zwei Striche' }, { w: 75, farbe: '#15803D', name: 'Vier Striche' }];

	const REGLER = [
		{ id: 'tempo', name: 'Tempo', min: 0, max: 60, schritt: 0.1, wert: 31.4, text: (v) => `${komma(v)} km/h` },
		{ id: 'wind', name: 'Wind', min: -30, max: 30, schritt: 1, wert: 12, text: (v) => v >= 0 ? `+${v} km/h Rückenwind` : `${v} km/h Gegenwind`, marken: [{ w: -15, farbe: '#D62839', name: 'Gegenwind rot' }, { w: -10, farbe: '#C2620A', name: 'Gegenwind orange' }, { w: 10, farbe: '#1B9A4A', name: 'Rückenwind grün' }] },
		{ id: 'kadenz', name: 'Kadenz', min: 0, max: 130, schritt: 1, wert: 88, text: (v) => `${v} /min`, marken: [{ w: 80, farbe: '#1B9A4A', name: 'Grüner Bereich ab 80' }, { w: 95, farbe: '#F5A307', name: 'Über 95 orange' }] },
		{ id: 'watt', name: 'Leistung', min: 0, max: 600, schritt: 1, wert: 182, text: (v) => `${v} W`, marken: [...ZONEN_WATT, { w: FTP, farbe: '#ffffff', name: 'FTP: darüber leert sich am Berg die Kraftreserve' }] },
		{ id: 'puls', name: 'Puls', min: 60, max: 200, schritt: 1, wert: 134, text: (v) => `${v} bpm`, marken: ZONEN_PULS },
		{ id: 'steigung', name: 'Steigung', min: -10, max: 15, schritt: 0.1, wert: 0.8, text: (v) => `${komma(v)} %`, marken: [{ w: -2, farbe: '#1D5FBF', name: 'Bergab blau' }, { w: 2, farbe: '#15803D', name: 'Grün' }, { w: 4, farbe: '#2f7df6', name: 'Bergansicht' }, { w: 5, farbe: '#FFD21F', name: 'Gelb' }, { w: 8, farbe: '#F58A07', name: 'Orange' }, { w: 12, farbe: '#C62828', name: 'Rot' }] },
		{ id: 'strecke', name: 'Strecke', min: 0, max: 200, schritt: 0.1, wert: 42.6, text: (v) => `${komma(v)} km`, marken: [{ w: GESAMT, farbe: '#ffffff', name: 'Ziel der Route' }] },
		{ id: 'gang', name: 'Gang', min: 1, max: 12, schritt: 1, wert: 8, text: (v) => `${v} von 12` },
		{ id: 'akkuKaroo', name: 'Akku Karoo', min: 0, max: 100, schritt: 1, wert: 85, text: (v) => `${v} %`, geraete: true, marken: AKKU },
		{ id: 'akkuSchaltung', name: 'Akku Schaltung', min: 0, max: 100, schritt: 1, wert: 74, text: (v) => `${v} %`, geraete: true, marken: AKKU },
		{ id: 'akkuRadar', name: 'Akku Radar', min: 0, max: 100, schritt: 1, wert: 60, text: (v) => `${v} %`, geraete: true, marken: AKKU },
		{ id: 'akkuPuls', name: 'Akku Pulsgurt', min: 0, max: 100, schritt: 1, wert: 40, text: (v) => `${v} %`, geraete: true, marken: AKKU }
	];

	const SZENEN = {
		flach: { name: 'Flach', icon: 'bike', werte: { tempo: 31.4, wind: 12, kadenz: 88, watt: 182, puls: 134, steigung: 0.8 } },
		anstieg: { name: 'Anstieg', icon: 'mountain', werte: { tempo: 16.2, wind: -6, kadenz: 71, watt: 312, puls: 168, steigung: 8.4 } },
		gegenwind: { name: 'Gegenwind', icon: 'wind', werte: { tempo: 22.8, wind: -22, kadenz: 84, watt: 245, puls: 151, steigung: 1.2 } },
		abfahrt: { name: 'Abfahrt', icon: 'trending-up', werte: { tempo: 54.6, wind: 4, kadenz: 0, watt: 0, puls: 112, steigung: -7.5 } }
	};

	const komma = (v, n = 1) => Number(v).toFixed(n).replace('.', ',');
	const begrenzen = (v, a, b) => Math.min(b, Math.max(a, v));

	// Tabler-Icons aus dem eigenen Sprite, je Farbe einmal als Bild
	const symbole = {};
	const bilder = {};
	let neuZeichnen = () => {};
	async function iconsLaden(pfad) {
		const text = await (await fetch(pfad)).text();
		const doc = new DOMParser().parseFromString(text, 'image/svg+xml');
		doc.querySelectorAll('symbol').forEach((s) => { symbole[s.id] = s.innerHTML; });
	}
	function icon(ctx, id, x, y, gr, farbe, dicke = 2) {
		const schluessel = `${id}|${farbe}|${dicke}`;
		let bild = bilder[schluessel];
		if (!bild) {
			if (!symbole[id]) return;
			bild = new Image();
			const malen = id.endsWith('-filled') ? `fill="${farbe}" stroke="none"` : `fill="none" stroke="${farbe}" stroke-width="${dicke}" stroke-linecap="round" stroke-linejoin="round"`;
			bild.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96" ${malen}>${symbole[id]}</svg>`);
			bild.onload = () => neuZeichnen();
			bilder[schluessel] = bild;
		}
		if (bild.complete && bild.naturalWidth) ctx.drawImage(bild, x - gr / 2, y - gr / 2, gr, gr);
	}

	// Zahlen wie 11:01, 104 m oder NP 195 in der schmalen Zahlenschrift, Wörter normal
	function istZahl(t) {
		const ziffern = (String(t).match(/[0-9]/g) || []).length;
		return ziffern > 0 && ziffern >= (String(t).match(/\p{L}/gu) || []).length;
	}

	function schrift(ctx, gr, dick = true, zahlen = false) {
		ctx.font = zahlen ? `700 ${gr}px KarooZahlen, "Roboto Condensed", Roboto, Arial, sans-serif` : `${dick ? 700 : 500} ${gr}px Roboto, "Helvetica Neue", Arial, sans-serif`;
	}

	function text(ctx, t, x, y, gr, farbe, lage = 'left', dick = true) {
		schrift(ctx, gr, dick, istZahl(t));
		ctx.fillStyle = farbe;
		ctx.textAlign = lage;
		ctx.textBaseline = 'alphabetic';
		ctx.fillText(t, x, y);
		return ctx.measureText(t).width;
	}

	// Zahl mit kleiner Nachkommastelle wie in der App
	function zahl(ctx, wert, x, y, gr, farbe, lage = 'left', nach = 1) {
		const voll = komma(Math.abs(wert), nach).split(',');
		const vorne = (wert < 0 ? '−' : '') + voll[0];
		const hinten = nach ? '.' + voll[1] : '';
		schrift(ctx, gr, true, true);
		const b1 = ctx.measureText(vorne).width;
		schrift(ctx, gr * 0.6, true, true);
		const b2 = ctx.measureText(hinten).width;
		const start = lage === 'right' ? x - b1 - b2 : lage === 'center' ? x - (b1 + b2) / 2 : x;
		text(ctx, vorne, start, y, gr, farbe);
		if (hinten) text(ctx, hinten, start + b1, y, gr * 0.6, farbe);
		return b1 + b2;
	}

	// Kurze Verläufe für Trendpfeil und Zeigerspur, nur solange die Seite offen ist
	const verlauf = { tempo: [], watt: [], puls: [] };
	function merken(name, wert) {
		const jetzt = Date.now();
		const liste = verlauf[name];
		if (!liste.length || liste[liste.length - 1].w !== wert) liste.push({ t: jetzt, w: wert });
		while (liste.length && jetzt - liste[0].t > 30000) liste.shift();
		return liste;
	}
	function tempoTrend(tempo) {
		const liste = merken('tempo', tempo);
		const alt = liste.find((p) => Date.now() - p.t < 5000);
		return alt ? tempo - alt.w : 0;
	}

	function kasten(ctx, x, y, b, h, farbe) {
		ctx.fillStyle = farbe;
		ctx.fillRect(x, y, b, h);
	}

	function hell(farbe, anteil) {
		const n = parseInt(farbe.slice(1), 16);
		const m = (c) => Math.round(c + (255 - c) * anteil);
		return `rgb(${m(n >> 16 & 255)},${m(n >> 8 & 255)},${m(n & 255)})`;
	}

	function dunkler(farbe, anteil) {
		const n = parseInt(farbe.slice(1), 16);
		const m = (c) => Math.round(c * anteil);
		return `rgb(${m(n >> 16 & 255)},${m(n >> 8 & 255)},${m(n & 255)})`;
	}

	function windFarbe(gegen) {
		if (gegen <= -10) return F.gruen;
		if (gegen >= 15) return F.rot;
		if (gegen >= 10) return F.windOrange;
		return F.windGrau;
	}

	function steigFarbe(p) {
		if (p < -2) return [F.blau, '#fff'];
		if (p < 2) return null;
		if (p < 5) return [F.steigGruen, '#fff'];
		if (p < 8) return [F.gelb, '#000'];
		if (p < 12) return [F.steigOrange, '#000'];
		return [F.steigRot, '#fff'];
	}

	function zone(wert, grenzen) {
		const i = grenzen.findIndex((g) => wert <= g);
		return i < 0 ? grenzen.length : i;
	}

	// Gelände der Strecke, gleich bei jedem Zeichnen
	const gelaende = Array.from({ length: 80 }, (_, i) => 120 + Math.sin(i / 7) * 40 + Math.sin(i / 2.3) * 12 + i * 1.6);

	function tachoBogen(ctx, cx, cy, r, anteil, farbe, farben, nacht, mittel, spur) {
		const von = Math.PI * 0.8;
		const bis = Math.PI * 2.2;
		const schrift = nacht ? '#fff' : '#000';
		// Spur der letzten 30 Sekunden, ältere Stellen blasser
		const jetzt = Date.now();
		(spur || []).forEach((p) => {
			const a = von + (bis - von) * begrenzen(p.w, 0, 1);
			ctx.globalAlpha = 0.55 * (1 - (jetzt - p.t) / 30000);
			ctx.strokeStyle = schrift;
			ctx.lineWidth = 4;
			ctx.beginPath();
			ctx.moveTo(cx + (r - 6) * Math.cos(a), cy + (r - 6) * Math.sin(a));
			ctx.lineTo(cx + (r + 8) * Math.cos(a), cy + (r + 8) * Math.sin(a));
			ctx.stroke();
		});
		ctx.globalAlpha = 1;
		// Feiner Innenkreis mit Marke für den Schnitt
		ctx.strokeStyle = nacht ? '#585858' : '#B4B4B4';
		ctx.lineWidth = 2;
		ctx.beginPath();
		ctx.arc(cx, cy, r - 12, von, bis);
		ctx.stroke();
		if (mittel != null) {
			const a = von + (bis - von) * begrenzen(mittel, 0, 1);
			ctx.strokeStyle = schrift;
			ctx.lineWidth = 5;
			ctx.beginPath();
			ctx.moveTo(cx + (r - 18) * Math.cos(a), cy + (r - 18) * Math.sin(a));
			ctx.lineTo(cx + (r - 7) * Math.cos(a), cy + (r - 7) * Math.sin(a));
			ctx.stroke();
		}
		ctx.lineCap = 'butt';
		farben.forEach((f, i) => {
			ctx.beginPath();
			ctx.strokeStyle = nacht ? dunkler(f, 0.55) : hell(f, 0.6);
			ctx.lineWidth = 12;
			ctx.arc(cx, cy, r, von + (bis - von) * i / farben.length, von + (bis - von) * (i + 1) / farben.length);
			ctx.stroke();
		});
		const winkel = von + (bis - von) * begrenzen(anteil, 0, 1);
		ctx.beginPath();
		ctx.strokeStyle = farbe;
		ctx.lineWidth = 16;
		ctx.arc(cx, cy, r, Math.max(von, winkel - 0.12), winkel);
		ctx.stroke();
	}

	function kopf(ctx, w, s, nacht) {
		const gegen = -w.wind;
		const grund = nacht ? dunkler(windFarbe(gegen), 0.5) : windFarbe(gegen);
		kasten(ctx, 0, OBEN, B, 196, grund);
		// Tempo der letzten zehn Minuten als helle Fläche
		ctx.beginPath();
		ctx.moveTo(0, OBEN + 150);
		for (let i = 0; i <= 60; i++) ctx.lineTo(i * 8, OBEN + 150 - (40 + Math.sin(i / 5) * 14 + Math.sin(i / 1.7) * 6) * (0.4 + w.tempo / 60));
		ctx.lineTo(B, OBEN + 150);
		ctx.fillStyle = 'rgba(255,255,255,.14)';
		ctx.fill();
		// Feine Linie auf Höhe des Schnitts
		const schnittY = OBEN + 150 - (40 + 6) * (0.4 + 27.2 / 60);
		kasten(ctx, 0, schnittY, B, 2, 'rgba(255,255,255,.6)');
		// Tempo mit weichem Schatten, die Nachkommastelle halb so groß
		ctx.save();
		ctx.shadowColor = 'rgba(0,0,0,.35)';
		ctx.shadowBlur = 8;
		ctx.shadowOffsetX = 3;
		ctx.shadowOffsetY = 4;
		const breite = zahl(ctx, Math.floor(w.tempo), 12, OBEN + 128, 146, '#fff', 'left', 0);
		text(ctx, '.' + komma(w.tempo).split(',')[1], 14 + breite, OBEN + 128, 73, '#fff');
		ctx.restore();
		const kmh = text(ctx, 'km/h', 18 + breite, OBEN + 56, 30, '#fff');
		// Trendpfeil: schneller oder langsamer als vor ein paar Sekunden
		const trend = tempoTrend(w.tempo);
		if (Math.abs(trend) >= 1.5) {
			const x = 18 + breite + kmh + 18;
			ctx.fillStyle = '#fff';
			ctx.beginPath();
			if (trend > 0) { ctx.moveTo(x - 13, OBEN + 56); ctx.lineTo(x, OBEN + 34); ctx.lineTo(x + 13, OBEN + 56); } else { ctx.moveTo(x - 13, OBEN + 34); ctx.lineTo(x, OBEN + 56); ctx.lineTo(x + 13, OBEN + 34); }
			ctx.fill();
		}
		// Windpfeil: nach oben bei Rückenwind, mit Gradskala und Bogen für Seitenwind
		ctx.strokeStyle = 'rgba(255,255,255,.55)';
		ctx.lineWidth = 3;
		ctx.beginPath();
		ctx.arc(410, OBEN + 72, 54, 0, Math.PI * 2);
		ctx.stroke();
		for (let i = 0; i < 8; i++) {
			const a = i * Math.PI / 4;
			ctx.beginPath();
			ctx.moveTo(410 + 45 * Math.cos(a), OBEN + 72 + 45 * Math.sin(a));
			ctx.lineTo(410 + 54 * Math.cos(a), OBEN + 72 + 54 * Math.sin(a));
			ctx.stroke();
		}
		const seite = Math.sin((w.wind >= 0 ? 15 : 195) * Math.PI / 180);
		ctx.strokeStyle = '#fff';
		ctx.lineWidth = 7;
		ctx.lineCap = 'round';
		ctx.beginPath();
		const mitte = seite > 0 ? Math.PI : 0;
		const bogen = Math.abs(seite) * Math.PI * 100 / 180;
		ctx.arc(410, OBEN + 72, 54, mitte - bogen / 2, mitte + bogen / 2);
		ctx.stroke();
		ctx.lineCap = 'butt';
		ctx.save();
		ctx.translate(410, OBEN + 72);
		ctx.rotate((w.wind >= 0 ? 15 : 195) * Math.PI / 180);
		ctx.lineWidth = 8;
		ctx.lineCap = 'round';
		ctx.lineJoin = 'round';
		ctx.beginPath();
		ctx.moveTo(0, 32);
		ctx.lineTo(0, -32);
		ctx.moveTo(-20, -12);
		ctx.lineTo(0, -32);
		ctx.lineTo(20, -12);
		ctx.stroke();
		ctx.restore();
		kasten(ctx, 0, OBEN + 150, B, 46, 'rgba(0,0,0,.14)');
		text(ctx, w.wind >= 0 ? `+${w.wind} Rückenwind` : `${w.wind} Gegenwind`.replace('-', '−'), 14, OBEN + 183, 28, '#fff');
		const boeen = Math.round(Math.abs(w.wind) * 1.8 + 4);
		icon(ctx, 'wind', 292, OBEN + 173, 26, '#fff');
		text(ctx, `${Math.abs(w.wind) + 2}/${boeen}`, 308, OBEN + 183, 28, '#fff');
		icon(ctx, 'temperature', 414, OBEN + 173, 24, '#fff');
		text(ctx, '4°', 470, OBEN + 183, 28, '#fff', 'right');
	}

	function wattZeile(ctx, w, s, nacht) {
		const y = OBEN + 196;
		const schriftFarbe = nacht ? '#fff' : '#000';
		const neben = schriftFarbe;
		const wz = zone(w.watt, [FTP * 0.55, FTP * 0.75, FTP * 0.9, FTP * 1.05, FTP * 1.2, FTP * 1.5]);
		const pz = zone(w.puls, [HFMAX * 0.6, HFMAX * 0.7, HFMAX * 0.8, HFMAX * 0.9]);
		const wGrund = wz >= 5 ? (nacht ? '#4a1a20' : '#FBD3D6') : wz === 4 ? (nacht ? '#4a3014' : '#FCE3C8') : (nacht ? NACHT : '#fff');
		const pGrund = pz >= 4 ? (nacht ? '#4a1a20' : '#FBD3D6') : pz === 3 ? (nacht ? '#4a3014' : '#FCE3C8') : (nacht ? NACHT : '#fff');
		kasten(ctx, 0, y, 196, 190, wGrund);
		kasten(ctx, 196, y, 88, 190, nacht ? NACHT : '#fff');
		kasten(ctx, 284, y, 196, 190, pGrund);
		// Leistung
		icon(ctx, 'bolt', 18, y + 18, 24, ZONEN[Math.min(wz, 6)]);
		const wattSpur = merken('watt', w.watt / (FTP * 1.6)).slice(0, -1);
		tachoBogen(ctx, 98, y + 100, 72, w.watt / (FTP * 1.6), ZONEN[Math.min(wz, 6)], ZONEN, nacht, w.watt * 1.07 / (FTP * 1.6), wattSpur);
		text(ctx, 'W', 98, y + 66, 22, neben, 'center');
		zahl(ctx, w.watt, 98, y + 124, 64, schriftFarbe, 'center', 0);
		// Über der FTP ein oranger Rahmen
		if (w.watt > FTP) {
			ctx.strokeStyle = F.orange;
			ctx.lineWidth = 6;
			ctx.strokeRect(3, y + 3, 190, 184);
		}
		text(ctx, s.nebenWatt(w), 98, y + 178, 26, schriftFarbe, 'center');
		// Kadenz
		icon(ctx, 'refresh', 240, y + 18, 24, neben);
		text(ctx, String(Math.round(w.kadenz)), 240, y + 74, 56, schriftFarbe, 'center');
		const gut = w.kadenz >= 80 && w.kadenz <= 95;
		kasten(ctx, 248, y + 92, 6, 50, nacht ? '#383838' : '#DFDFDF');
		kasten(ctx, 246, y + 142 - begrenzen((w.kadenz - 50) / 70, 0, 1) * 50 - 5, 10, 10, gut ? F.gruen : F.orange);
		text(ctx, '▸', 226, y + 130, 22, schriftFarbe, 'center');
		text(ctx, s.nebenKadenz(w), 240, y + 178, 26, schriftFarbe, 'center');
		// Puls
		icon(ctx, 'heart', 302, y + 18, 24, ZONEN[Math.min(pz + 1, 6)]);
		const pulsSpur = merken('puls', (w.puls - 60) / (HFMAX - 60)).slice(0, -1);
		tachoBogen(ctx, 382, y + 100, 72, (w.puls - 60) / (HFMAX - 60), ZONEN[Math.min(pz + 1, 6)], ZONEN.slice(1, 6), nacht, (w.puls * 0.97 - 60) / (HFMAX - 60), pulsSpur);
		text(ctx, 'BPM', 382, y + 66, 22, neben, 'center');
		zahl(ctx, w.puls, 382, y + 124, 64, schriftFarbe, 'center', 0);
		text(ctx, s.nebenPuls(w), 382, y + 178, 26, schriftFarbe, 'center');
		linien(ctx, [196, 284], y, 190, nacht);
	}

	function linien(ctx, xs, y, h, nacht) {
		ctx.fillStyle = nacht ? '#585858' : '#B4B4B4';
		xs.forEach((x) => ctx.fillRect(x - 1, y, 2, h));
		ctx.fillRect(0, y, B, 2);
	}

	function streckeZeile(ctx, w, s, nacht) {
		const y = OBEN + 386;
		const schriftFarbe = nacht ? '#fff' : '#000';
		const neben = schriftFarbe;
		if (s.berg) {
			const blau = nacht ? '#4C8DFF' : F.blau;
			kasten(ctx, 0, y, B, 96, blau);
			const hoch = Math.max(0.1, 2.4 - w.strecke % 2.3);
			const hm = Math.round(hoch * 10 * w.steigung);
			const min = w.tempo > 1 ? hoch / w.tempo * 60 : 0;
			const felder = [['mountain', 'km hoch', komma(hoch)], ['trending-up', 'Hm', String(hm)], ['clock', 'Min.', `${Math.floor(min)}:${String(Math.round(min % 1 * 60)).padStart(2, '0')}`]];
			felder.forEach(([ic, name, wert], i) => {
				const x = i * 160;
				icon(ctx, ic, x + 18, y + 18, 22, '#fff');
				text(ctx, name, x + 150, y + 26, 22, '#fff', 'right');
				text(ctx, wert, x + 80, y + 86, 52, '#fff', 'center');
			});
			ctx.fillStyle = 'rgba(255,255,255,.35)';
			ctx.fillRect(159, y, 2, 96);
			ctx.fillRect(319, y, 2, 96);
			// Kraftreserve
			const reserve = begrenzen(1 - Math.max(0, w.watt - FTP) / 220, 0, 1);
			kasten(ctx, 0, y + 96, B, 14, nacht ? '#383838' : '#DFDFDF');
			kasten(ctx, 0, y + 96, B * reserve, 14, reserve < 0.25 ? F.rot : reserve < 0.5 ? F.orange : (nacht ? '#35C46A' : F.gut));
			return;
		}
		kasten(ctx, 0, y, B, 110, nacht ? NACHT : '#fff');
		const rest = Math.max(0, GESAMT - w.strecke);
		icon(ctx, 'route', 18, y + 18, 22, neben);
		text(ctx, 'km', 120, y + 26, 22, neben, 'center');
		icon(ctx, 'flag', 222, y + 18, 22, neben);
		zahl(ctx, w.strecke, 6, y + 92, 82, schriftFarbe);
		zahl(ctx, rest, 234, y + 92, 44, schriftFarbe, 'right');
		kasten(ctx, 0, y + 102, 240, 8, nacht ? '#383838' : '#DFDFDF');
		kasten(ctx, 0, y + 102, 240 * begrenzen(w.strecke / Math.max(GESAMT, w.strecke), 0, 1), 8, nacht ? '#4C8DFF' : F.blau);
		const schnitt = 27.2;
		icon(ctx, 'gauge', 258, y + 18, 22, neben);
		text(ctx, 'km/h', 360, y + 26, 22, neben, 'center');
		zahl(ctx, schnitt, 246, y + 92, 82, schriftFarbe);
		const diff = w.tempo - schnitt;
		text(ctx, (diff >= 0 ? '+' : '−') + komma(Math.abs(diff)), 474, y + 92, 44, schriftFarbe, 'right');
		kasten(ctx, 240, y + 102, 240, 8, nacht ? '#383838' : '#DFDFDF');
		kasten(ctx, diff >= 0 ? 360 : 360 + Math.max(-120, diff * 8), y + 102, Math.min(120, Math.abs(diff) * 8), 8, diff >= 0 ? F.gruen : F.rot);
		linien(ctx, [240], y, 110, nacht);
	}

	function gelaendeZeile(ctx, w, s, nacht) {
		const y = OBEN + 496;
		const schriftFarbe = nacht ? '#fff' : '#000';
		const neben = schriftFarbe;
		const farbe = steigFarbe(w.steigung);
		kasten(ctx, 0, y, B, 136, nacht ? NACHT : '#fff');
		const position = begrenzen(w.strecke / Math.max(GESAMT, w.strecke), 0, 1);
		if (s.berg) {
			const f = farbe || [nacht ? '#181818' : '#EFEFEF', schriftFarbe];
			kasten(ctx, 0, y, 184, 136, f[0]);
			icon(ctx, 'percentage', 22, y + 22, 26, f[1]);
			zahl(ctx, w.steigung, 92, y + 118, 92, f[1], 'center');
			// Profil des ganzen Anstiegs
			const punkte = Array.from({ length: 30 }, (_, i) => Math.pow(i / 29, 1.15));
			punkte.forEach((p, i) => {
				if (!i) return;
				const x0 = 184 + (i - 1) / 29 * 296;
				const x1 = 184 + i / 29 * 296;
				const proz = w.steigung * (0.7 + 0.6 * Math.sin(i / 4));
				const ff = steigFarbe(proz);
				ctx.fillStyle = ff ? ff[0] : '#9A9A9A';
				ctx.globalAlpha = i / 29 < 0.45 ? 0.35 : 1;
				ctx.beginPath();
				ctx.moveTo(x0, y + 128 - punkte[i - 1] * 100);
				ctx.lineTo(x1, y + 128 - p * 100);
				ctx.lineTo(x1, y + 136);
				ctx.lineTo(x0, y + 136);
				ctx.fill();
				ctx.globalAlpha = 1;
			});
			ctx.strokeStyle = schriftFarbe;
			ctx.lineWidth = 3;
			ctx.beginPath();
			punkte.forEach((p, i) => ctx[i ? 'lineTo' : 'moveTo'](184 + i / 29 * 296, y + 128 - p * 100));
			ctx.stroke();
			const px = 184 + 0.45 * 296;
			ctx.fillStyle = schriftFarbe;
			ctx.beginPath();
			ctx.arc(px, y + 128 - Math.pow(0.45, 1.15) * 100, 8, 0, Math.PI * 2);
			ctx.fill();
			return;
		}
		const werte = [['mountain', 148 + Math.round(w.strecke * 3), 0], ['percentage', w.steigung, 1], ['stairs-up', 7.3, 1], ['trending-up', 312 + Math.round(w.strecke * 2), 0]];
		// Ab 2 % füllt die Steigung ihre Kachel von unten als schräge Fläche, voll bei 15 %
		if (farbe && w.steigung >= 2) {
			const hoch = 102 * begrenzen(w.steigung / 15, 0.15, 1);
			ctx.fillStyle = nacht ? dunkler(farbe[0], 0.7) : farbe[0];
			ctx.beginPath();
			ctx.moveTo(120, y + 104);
			ctx.lineTo(120, y + 104 - hoch * 0.65);
			ctx.lineTo(240, y + 104 - hoch);
			ctx.lineTo(240, y + 104);
			ctx.fill();
		}
		werte.forEach(([ic, wert, nach], i) => {
			const x = i * 120;
			icon(ctx, ic, x + 18, y + 18, 22, schriftFarbe);
			zahl(ctx, wert, x + 60, y + 94, 72, schriftFarbe, 'center', nach);
		});
		// Gelände nach Steigung eingefärbt, voraus blasser, mit deiner Position
		const gy = (g) => y + 136 - (g - 100) / 6;
		for (let i = 1; i < gelaende.length; i++) {
			const x0 = (i - 1) / (gelaende.length - 1) * B;
			const x1 = i / (gelaende.length - 1) * B;
			const proz = (gelaende[i] - gelaende[i - 1]) / 1.2;
			const ff = proz >= 2 ? steigFarbe(proz) : null;
			ctx.fillStyle = ff ? ff[0] : (nacht ? '#35C46A' : F.gut);
			ctx.globalAlpha = x0 >= position * B ? 0.35 : (nacht ? 0.75 : 1);
			ctx.beginPath();
			ctx.moveTo(x0, y + 136);
			ctx.lineTo(x0, gy(gelaende[i - 1]));
			ctx.lineTo(x1, gy(gelaende[i]));
			ctx.lineTo(x1, y + 136);
			ctx.fill();
		}
		ctx.globalAlpha = 1;
		const gi = Math.round(position * (gelaende.length - 1));
		const px = position * B;
		const py = gy(gelaende[gi]);
		ctx.fillStyle = 'rgba(0,0,0,.3)';
		ctx.beginPath();
		ctx.arc(px + 1, py + 2, 11, 0, Math.PI * 2);
		ctx.fill();
		ctx.fillStyle = '#fff';
		ctx.beginPath();
		ctx.arc(px, py, 10, 0, Math.PI * 2);
		ctx.fill();
		ctx.fillStyle = nacht ? '#E6E6E6' : '#000';
		ctx.beginPath();
		ctx.arc(px, py, 6, 0, Math.PI * 2);
		ctx.fill();
		linien(ctx, [120, 240, 360], y, 104, nacht);
	}

	function statusZeile(ctx, w, s, nacht) {
		const y = OBEN + 632;
		const schriftFarbe = nacht ? '#fff' : '#000';
		const neben = schriftFarbe;
		kasten(ctx, 0, y, B, 94, nacht ? NACHT : '#fff');
		// Essen und Trinken
		const quittiert = s.quittiert && Date.now() - s.quittiert < 4000;
		if (quittiert) kasten(ctx, 0, y, 196, 94, F.gut);
		const fs = quittiert ? '#fff' : schriftFarbe;
		icon(ctx, 'bottle', 20, y + 22, 24, quittiert ? '#fff' : neben);
		text(ctx, quittiert ? 'Erledigt' : s.pause, 40, y + 42, 44, fs);
		kasten(ctx, 14, y + 52, 160, 7, quittiert ? 'rgba(255,255,255,.4)' : (nacht ? '#383838' : '#DFDFDF'));
		kasten(ctx, 14, y + 52, quittiert ? 160 : 100, 7, quittiert ? '#fff' : (nacht ? '#4C8DFF' : F.blau));
		icon(ctx, 'flame', 20, y + 76, 20, quittiert ? '#fff' : neben);
		text(ctx, `${Math.round(523 + w.strecke * 2)}`, 36, y + 84, 24, fs);
		text(ctx, 'kcal', 92, y + 84, 18, fs, 'left', false);
		// Gang
		icon(ctx, 'settings', 218, y + 24, 24, neben);
		text(ctx, String(w.gang), 238, y + 44, 50, schriftFarbe);
		for (let i = 0; i < 12; i++) {
			const h = 26 - i * 1.2;
			kasten(ctx, 210 + i * 12, y + 86 - h, 8, h, i + 1 === 13 - w.gang ? F.gruen : (nacht ? '#6A6A6A' : '#A8A8A8'));
		}
		// Rücklicht
		const an = s.licht !== 'Aus';
		kasten(ctx, 372, y, 108, 94, an ? (nacht ? F.gelb : F.licht) : (nacht ? '#8A8A8A' : '#767676'));
		icon(ctx, 'bulb', 426, y + 30, 34, nacht && an ? '#000' : '#fff');
		text(ctx, s.licht === 'Auto' && s.radar && !s.radar.vorbei ? 'Auto · an' : s.licht, 426, y + 80, s.radar ? 20 : 26, nacht && an ? '#000' : '#fff', 'center');
		linien(ctx, [196, 372], y, 94, nacht);
	}

	function statusleiste(ctx, w, nacht) {
		kasten(ctx, 0, 0, B, OBEN, '#000');
		const t = Math.floor(w.fahrzeit ?? 9023);
		text(ctx, `${Math.floor(t / 3600)}:${String(Math.floor(t / 60) % 60).padStart(2, '0')}:${String(t % 60).padStart(2, '0')}`, 20, 52, 40, '#fff', 'left', false);
		const uhr = new Date().toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' });
		const b = text(ctx, uhr, 462, 52, 40, '#fff', 'right', false);
		const ax = 462 - b - 30;
		ctx.strokeStyle = '#fff';
		ctx.lineWidth = 2;
		ctx.strokeRect(ax, 26, 14, 26);
		kasten(ctx, ax + 4, 22, 6, 4, '#fff');
		const fuell = w.akkuKaroo / 100 * 22;
		kasten(ctx, ax + 2, 50 - fuell, 10, fuell, w.akkuKaroo < 15 ? F.rot : '#fff');
		text(ctx, `${w.akkuKaroo}%`, ax - 8, 52, 28, '#fff', 'right', false);
	}

	// Überlagerungen nach einem Tipp
	function schnellzugriff(ctx) {
		kasten(ctx, 0, OBEN, B, H - OBEN, 'rgba(0,0,0,.82)');
		const tasten = [['adjustments', 'Control'], ['wifi', 'WLAN'], ['map', 'Karte'], ['home', 'Zuhause'], ['sun', 'Display aus'], ['lock', 'Sperre'], ['message-circle', 'Nachricht'], ['bulb', 'Rücklicht'], ['music', 'Spotify']];
		text(ctx, 'Schnellzugriff', 24, OBEN + 62, 34, '#fff');
		tasten.forEach(([ic, name], i) => {
			const x = 18 + (i % 3) * 152;
			const yy = OBEN + 96 + Math.floor(i / 3) * 150;
			const farbe = name === 'Rücklicht' ? F.orange : name === 'Nachricht' ? F.blau : '#3A4652';
			ctx.fillStyle = farbe;
			ctx.beginPath();
			ctx.roundRect(x, yy, 140, 134, 14);
			ctx.fill();
			icon(ctx, ic, x + 70, yy + 52, 44, '#fff');
			text(ctx, name, x + 70, yy + 112, 22, '#fff', 'center');
		});
		text(ctx, 'Tippen zum Schließen', B / 2, H - 30, 22, '#C4C4C4', 'center', false);
	}

	function lichtwahl(ctx, s) {
		kasten(ctx, 0, OBEN, B, H - OBEN, 'rgba(0,0,0,.6)');
		['Auto', 'An', 'Aus'].forEach((n, i) => {
			const y = OBEN + 200 + i * 130;
			ctx.fillStyle = s.licht === n ? F.orange : '#3A4652';
			ctx.beginPath();
			ctx.roundRect(40, y, 400, 110, 16);
			ctx.fill();
			icon(ctx, 'bulb', 110, y + 55, 44, s.licht === n ? '#000' : '#fff');
			text(ctx, n, 160, y + 70, 40, s.licht === n ? '#000' : '#fff');
		});
	}

	function geraete(ctx, w, nacht) {
		const grund = nacht ? NACHT : '#fff';
		const schriftFarbe = nacht ? '#fff' : '#000';
		kasten(ctx, 0, OBEN, B, H - OBEN, grund);
		const liste = [
			{ name: `Karoo ${w.akkuKaroo} %`, icon: 'device-mobile', akku: w.akkuKaroo },
			{ name: 'Schaltwerk', icon: 'settings', akku: w.akkuSchaltung },
			{ name: 'Varia', icon: 'radar-2', akku: w.akkuRadar },
			{ name: 'Pulsgurt', icon: 'heart', akku: w.akkuPuls },
			{ name: 'Power', icon: 'bolt', akku: 90 },
			{ name: 'Hebel links', icon: 'hand-finger', akku: Math.min(100, w.akkuSchaltung + 15) },
			{ name: 'Hebel rechts', icon: 'hand-finger', akku: Math.min(100, w.akkuSchaltung + 10) }
		];
		// Fast leere Akkus stehen groß oben
		const knapp = liste.filter((g) => g.akku < 25).sort((a, b) => a.akku - b.akku);
		const rest = liste.filter((g) => g.akku >= 25);
		let y = OBEN + 4;
		knapp.forEach((g) => {
			const leer = g.akku < 10;
			const farbe = leer ? '#C62828' : F.orange;
			const sf = leer ? '#fff' : '#000';
			ctx.fillStyle = farbe;
			ctx.beginPath();
			ctx.roundRect(6, y, 468, 82, 8);
			ctx.fill();
			icon(ctx, g.icon, 48, y + 41, 42, sf);
			text(ctx, g.name.replace(/ \d+ %$/, ''), 88, y + 54, 34, sf);
			text(ctx, leer ? 'Leer' : 'Tief', 390, y + 52, 28, sf, 'right');
			akku(ctx, 404, y + 28, g.akku, sf, true);
			y += 90;
		});
		ctx.fillStyle = nacht ? '#585858' : '#B4B4B4';
		ctx.fillRect(0, y, B, 2);
		rest.forEach((g, i) => {
			const x = (i % 2) * 240;
			const yy = y + Math.floor(i / 2) * 118;
			if (yy + 118 > H - 90) return;
			icon(ctx, g.icon, x + 34, yy + 36, 30, schriftFarbe);
			akku(ctx, x + 172, yy + 22, g.akku, nacht ? '#35C46A' : '#15803D');
			text(ctx, g.name, x + 16, yy + 94, 30, schriftFarbe);
			ctx.fillStyle = nacht ? '#585858' : '#B4B4B4';
			ctx.fillRect(0, yy + 117, B, 2);
			if (i % 2 === 0) ctx.fillRect(239, yy, 2, 118);
		});
		const lichtY = H - 84;
		ctx.fillStyle = F.orange;
		ctx.beginPath();
		ctx.roundRect(6, lichtY, 468, 78, 8);
		ctx.fill();
		icon(ctx, 'bulb', 48, lichtY + 39, 40, '#000');
		text(ctx, 'Rücklicht', 88, lichtY + 52, 34, '#000');
		text(ctx, 'Auto · an', 462, lichtY + 50, 28, '#000', 'right');
	}

	function akku(ctx, x, y, prozent, farbe, ohneStriche = false) {
		ctx.strokeStyle = farbe;
		ctx.lineWidth = 4;
		ctx.beginPath();
		ctx.roundRect(x, y, 44, 26, 5);
		ctx.stroke();
		kasten(ctx, x + 44, y + 8, 4, 10, farbe);
		const striche = prozent < 10 ? 0 : prozent < 25 ? 1 : prozent < 50 ? 2 : prozent < 75 ? 3 : 4;
		for (let i = 0; i < (ohneStriche && striche === 0 ? 0 : striche); i++) kasten(ctx, x + 6 + i * 9, y + 6, 6, 14, farbe);
	}

	// Radarbalken unten wie in der App: Werte oben, Straße mit Fahrrad rechts und Autos von links
	function radar(ctx, r) {
		const h = 94;
		const y = H - h;
		if (r.vorbei) {
			kasten(ctx, 0, y, B, h, '#75F84D');
			icon(ctx, 'circle-check-filled', 120, y + 47, 50, '#000');
			text(ctx, 'Auto vorbei', 160, y + 60, 38, '#000');
			return;
		}
		const farbe = r.schnell ? '#E83121' : '#F9ED4E';
		const schrift = r.schnell ? '#fff' : '#000';
		kasten(ctx, 0, y, B, 58, farbe);
		const b = text(ctx, String(Math.round(r.meter)), 14, y + 46, 48, schrift);
		text(ctx, 'm', 20 + b, y + 46, 26, schrift);
		text(ctx, `${Math.max(0, Math.round(r.sekunden))} s`, 226, y + 43, 33, schrift, 'center');
		text(ctx, `+${Math.round(r.kmh)} km/h`, 468, y + 43, 33, schrift, 'right');
		kasten(ctx, 0, y + 58, B, 36, '#000');
		for (let i = 0; i < 12; i++) kasten(ctx, 6 + i * 40, y + 75, 20, 3, '#A0A0A0');
		icon(ctx, 'bike', 459, y + 76, 34, '#75F84D');
		const x = 417 - Math.min(140, r.meter) / 140 * 398;
		kasten(ctx, x - 20, y + 60, 40, 32, '#000');
		icon(ctx, 'car-filled', x, y + 76, 36, farbe);
	}

	function zeichnen(ctx, w, s) {
		const nacht = s.nacht;
		ctx.clearRect(0, 0, B, H);
		statusleiste(ctx, w, nacht);
		if (s.seite === 'geraete') {
			geraete(ctx, w, nacht);
			if (s.radar) radar(ctx, s.radar);
			return;
		}
		kopf(ctx, w, s, nacht);
		wattZeile(ctx, w, s, nacht);
		streckeZeile(ctx, w, s, nacht);
		gelaendeZeile(ctx, w, s, nacht);
		statusZeile(ctx, w, s, nacht);
		if (s.offen === 'schnell') schnellzugriff(ctx);
		if (s.offen === 'licht') lichtwahl(ctx, s);
		if (s.radar) radar(ctx, s.radar);
	}

	// Wohin ein Tipp auf die Komplettseite trifft
	function treffer(x, y, s) {
		if (s.seite === 'geraete') return 'geraete';
		if (s.offen) return 'zu';
		const f = y - OBEN;
		if (f < 0) return null;
		if (f < 196) return 'schnell';
		if (f < 386) return x < 196 ? 'watt' : x < 284 ? 'kadenz' : 'puls';
		if (f < 496) return s.bergMoeglich ? 'berg' : null;
		if (f < 632) return null;
		if (x < 196) return 'essen';
		if (x >= 372) return 'licht';
		return null;
	}

	return { REGLER, SZENEN, zeichnen, treffer, iconsLaden, komma, set neu(f) { neuZeichnen = f; }, B, H };
})();
