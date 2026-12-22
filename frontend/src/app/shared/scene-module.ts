import { Component, input } from '@angular/core';

/**
 * Scene animee d'un module, en SVG et animations CSS : elle montre ce que fait
 * le module (le camion suivi par GPS, le produit scanne a la caisse, la commande
 * livree, l'argent qui circule, le pointage par code QR). Decorative : masquee
 * aux lecteurs d'ecran, figee si l'utilisateur limite les animations.
 */
@Component({
  selector: 'app-scene-module',
  template: `
    @switch (code()) {
      @case ('GESTION_PARC') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <circle cx="660" cy="110" r="46" fill="#fde68a" opacity=".85"/>
          <path d="M0 420 Q120 330 260 390 T520 370 T800 360 V460 H0Z" fill="#0b4f80" opacity=".55"/>
          <path d="M0 440 Q160 380 330 420 T800 400 V470 H0Z" fill="#0a3d66" opacity=".7"/>
          <rect x="0" y="455" width="800" height="110" fill="#1e293b"/>
          <line class="route" x1="0" y1="510" x2="800" y2="510" stroke="#fbbf24" stroke-width="8" stroke-dasharray="46 34"/>
          <!-- carte de mission -->
          <g class="flotte">
            <rect x="70" y="80" width="230" height="96" rx="14" fill="#fff" opacity=".96"/>
            <text x="90" y="112" font-size="17" font-weight="700" fill="#0f172a">Mission M-024</text>
            <text x="90" y="136" font-size="14" fill="#475569">Lome → Kara · 412 km</text>
            <rect x="90" y="150" width="190" height="10" rx="5" fill="#e2e8f0"/>
            <rect class="progression" x="90" y="150" width="190" height="10" rx="5" fill="#0ea5e9"/>
          </g>
          <!-- camion -->
          <g class="cahot">
            <rect x="200" y="320" width="230" height="120" rx="10" fill="#f8fafc"/>
            <rect x="200" y="320" width="230" height="22" rx="10" fill="#cbd5e1"/>
            <text x="214" y="400" font-size="24" font-weight="800" fill="#0b3a63" letter-spacing="1">NOVA</text>
            <rect x="290" y="372" width="120" height="8" rx="4" fill="#38bdf8"/>
            <path d="M436 350h70q18 0 28 16l26 40v34h-124z" fill="#0ea5e9"/>
            <path d="M450 362h50q10 0 16 9l18 28h-84z" fill="#e0f2fe"/>
            <rect x="548" y="420" width="16" height="10" rx="3" fill="#fde047"/>
            <g class="roue" style="transform-origin: 250px 448px"><circle cx="250" cy="448" r="26" fill="#0f172a"/><circle cx="250" cy="448" r="10" fill="#94a3b8"/><rect x="246" y="426" width="8" height="44" fill="#475569"/></g>
            <g class="roue" style="transform-origin: 320px 448px"><circle cx="320" cy="448" r="26" fill="#0f172a"/><circle cx="320" cy="448" r="10" fill="#94a3b8"/><rect x="316" y="426" width="8" height="44" fill="#475569"/></g>
            <g class="roue" style="transform-origin: 500px 448px"><circle cx="500" cy="448" r="26" fill="#0f172a"/><circle cx="500" cy="448" r="10" fill="#94a3b8"/><rect x="496" y="426" width="8" height="44" fill="#475569"/></g>
          </g>
          <!-- suivi GPS -->
          <circle class="onde" cx="390" cy="292" r="18" fill="none" stroke="#f43f5e" stroke-width="4"/>
          <circle class="onde retard" cx="390" cy="292" r="18" fill="none" stroke="#f43f5e" stroke-width="4"/>
          <g class="flotte">
            <path d="M390 292c0-34 34-52 34-84a34 34 0 0 0-68 0c0 32 34 50 34 84z" fill="#f43f5e"/>
            <circle cx="390" cy="208" r="13" fill="#fff"/>
          </g>
          <!-- maintenance -->
          <g class="apparait">
            <rect x="560" y="200" width="170" height="64" rx="14" fill="#fff" opacity=".96"/>
            <circle cx="590" cy="232" r="16" fill="#fef3c7"/>
            <path d="M584 238l10-10m-3-7a7 7 0 0 0 9 9" stroke="#b45309" stroke-width="4" stroke-linecap="round" fill="none"/>
            <text x="614" y="228" font-size="14" font-weight="700" fill="#0f172a">Vidange</text>
            <text x="614" y="248" font-size="13" fill="#b45309">dans 3 jours</text>
          </g>
        </svg>
      }
      @case ('POINT_DE_VENTE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <rect x="60" y="420" width="680" height="26" rx="6" fill="#a7f3d0"/>
          <rect x="80" y="446" width="640" height="110" fill="#047857" opacity=".75"/>
          <!-- produit qui glisse vers la douchette -->
          <g class="glisse">
            <rect x="110" y="352" width="78" height="68" rx="8" fill="#fbbf24"/>
            <rect x="110" y="352" width="78" height="18" rx="8" fill="#f59e0b"/>
            <g stroke="#78350f" stroke-width="3"><path d="M124 382v26M132 382v26M138 382v26M148 382v26M154 382v26M164 382v26M172 382v26"/></g>
          </g>
          <!-- douchette et faisceau -->
          <path d="M268 300h58a12 12 0 0 1 12 12v12a12 12 0 0 1-12 12h-24l-8 44h-20l6-44h-12z" fill="#1f2937"/>
          <path class="faisceau" d="M330 330 L300 420 L360 420Z" fill="#f43f5e" opacity=".55"/>
          <!-- ecran de caisse -->
          <rect x="420" y="170" width="230" height="170" rx="16" fill="#0f172a"/>
          <rect x="436" y="186" width="198" height="138" rx="8" fill="#ecfdf5"/>
          <text x="450" y="214" font-size="14" fill="#065f46">Riz 25 kg</text><text x="604" y="214" font-size="14" fill="#065f46" text-anchor="end">18 000</text>
          <text x="450" y="238" font-size="14" fill="#065f46">Huile 5 L</text><text x="604" y="238" font-size="14" fill="#065f46" text-anchor="end">7 500</text>
          <g class="ligne-ajoutee"><text x="450" y="262" font-size="14" font-weight="700" fill="#065f46">Sucre 1 kg</text><text x="604" y="262" font-size="14" font-weight="700" fill="#065f46" text-anchor="end">900</text></g>
          <rect x="448" y="278" width="174" height="32" rx="8" fill="#10b981"/>
          <text class="clignote" x="535" y="300" font-size="17" font-weight="800" fill="#fff" text-anchor="middle">Total 26 400 F</text>
          <path d="M520 340l-14 80h58l-14-80z" fill="#1f2937"/>
          <!-- imprimante et ticket -->
          <rect x="660" y="340" width="90" height="80" rx="12" fill="#e5e7eb"/>
          <rect x="676" y="350" width="58" height="8" rx="4" fill="#9ca3af"/>
          <g class="ticket" style="transform-origin: 705px 350px">
            <rect x="680" y="200" width="50" height="150" fill="#fff"/>
            <path d="M688 222h34M688 240h26M688 258h34M688 276h20M688 300h34" stroke="#94a3b8" stroke-width="4"/>
          </g>
          <!-- pieces -->
          <circle class="piece" cx="610" cy="400" r="14" fill="#facc15" stroke="#ca8a04" stroke-width="3"/>
          <circle class="piece retard" cx="640" cy="404" r="12" fill="#facc15" stroke="#ca8a04" stroke-width="3"/>
        </svg>
      }
      @case ('MARKETPLACE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <rect x="0" y="470" width="800" height="90" fill="#7c2d12" opacity=".7"/>
          <line class="route" x1="0" y1="515" x2="800" y2="515" stroke="#fed7aa" stroke-width="6" stroke-dasharray="36 28"/>
          <!-- telephone : la boutique en ligne -->
          <rect x="70" y="90" width="180" height="340" rx="28" fill="#1f2937"/>
          <rect x="84" y="118" width="152" height="290" rx="16" fill="#fff7ed"/>
          <rect x="98" y="132" width="124" height="54" rx="10" fill="#fdba74"/>
          <text x="160" y="166" font-size="16" font-weight="800" fill="#7c2d12" text-anchor="middle">Chez Ama</text>
          <g fill="#fed7aa"><rect x="98" y="198" width="58" height="58" rx="8"/><rect x="164" y="198" width="58" height="58" rx="8"/><rect x="98" y="264" width="58" height="58" rx="8"/><rect x="164" y="264" width="58" height="58" rx="8"/></g>
          <circle cx="127" cy="227" r="14" fill="#f97316"/><rect x="180" y="214" width="26" height="28" rx="4" fill="#fb923c"/>
          <circle cx="127" cy="293" r="14" fill="#ea580c"/><rect x="180" y="280" width="26" height="28" rx="4" fill="#f97316"/>
          <rect class="bouton-pulse" x="98" y="340" width="124" height="44" rx="22" fill="#ea580c"/>
          <text x="160" y="368" font-size="15" font-weight="800" fill="#fff" text-anchor="middle">Commander</text>
          <!-- colis qui part du telephone -->
          <g class="colis-vole"><rect x="230" y="300" width="36" height="32" rx="5" fill="#fb923c"/><path d="M230 312h36M248 300v32" stroke="#7c2d12" stroke-width="3"/></g>
          <!-- maison du client -->
          <path d="M600 330l80-70 80 70z" fill="#c2410c"/>
          <rect x="616" y="330" width="128" height="140" fill="#fff7ed"/>
          <rect x="666" y="400" width="34" height="70" rx="4" fill="#fdba74"/>
          <rect x="628" y="350" width="30" height="30" rx="4" fill="#fed7aa"/><rect x="704" y="350" width="30" height="30" rx="4" fill="#fed7aa"/>
          <g class="livre"><circle cx="740" cy="300" r="26" fill="#22c55e"/><path d="M727 300l9 9 17-19" stroke="#fff" stroke-width="6" fill="none" stroke-linecap="round" stroke-linejoin="round"/></g>
          <!-- livreur a moto -->
          <g class="moto">
            <circle cx="330" cy="482" r="22" fill="#111827"/><circle cx="330" cy="482" r="8" fill="#9ca3af"/>
            <circle cx="430" cy="482" r="22" fill="#111827"/><circle cx="430" cy="482" r="8" fill="#9ca3af"/>
            <path d="M330 482l40-40h50l10 40" stroke="#dc2626" stroke-width="12" fill="none" stroke-linejoin="round"/>
            <rect x="300" y="404" width="56" height="48" rx="6" fill="#fb923c"/>
            <path d="M300 420h56" stroke="#7c2d12" stroke-width="3"/>
            <circle cx="392" cy="392" r="16" fill="#1d4ed8"/>
            <path d="M380 408h26l10 34h-36z" fill="#f97316"/>
            <path d="M412 420l22 2" stroke="#1f2937" stroke-width="6" stroke-linecap="round"/>
          </g>
        </svg>
      }
      @case ('AGENCES') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <!-- agence -->
          <rect x="70" y="200" width="240" height="250" rx="12" fill="#eef2ff"/>
          <rect x="70" y="200" width="240" height="56" rx="12" fill="#4f46e5"/>
          <text x="190" y="236" font-size="22" font-weight="800" fill="#fff" text-anchor="middle">AGENCE</text>
          <g><rect x="70" y="256" width="40" height="18" fill="#facc15"/><rect x="110" y="256" width="40" height="18" fill="#fff"/><rect x="150" y="256" width="40" height="18" fill="#facc15"/><rect x="190" y="256" width="40" height="18" fill="#fff"/><rect x="230" y="256" width="40" height="18" fill="#facc15"/><rect x="270" y="256" width="40" height="18" fill="#fff"/></g>
          <rect x="96" y="300" width="188" height="70" rx="8" fill="#c7d2fe"/>
          <circle cx="190" cy="318" r="16" fill="#312e81"/><path d="M168 360a22 22 0 0 1 44 0z" fill="#312e81"/>
          <rect x="70" y="370" width="240" height="80" fill="#a5b4fc"/>
          <!-- soldes cash et virtuel -->
          <g>
            <text x="96" y="404" font-size="13" font-weight="700" fill="#1e1b4b">Cash</text>
            <rect x="150" y="394" width="130" height="12" rx="6" fill="#e0e7ff"/><rect class="solde-cash" x="150" y="394" width="130" height="12" rx="6" fill="#16a34a"/>
            <text x="96" y="430" font-size="13" font-weight="700" fill="#1e1b4b">Virtuel</text>
            <rect x="150" y="420" width="130" height="12" rx="6" fill="#e0e7ff"/><rect class="solde-virtuel" x="150" y="420" width="130" height="12" rx="6" fill="#7c3aed"/>
          </g>
          <!-- trajet de l'argent -->
          <path d="M310 290 Q440 150 560 250" stroke="#c7d2fe" stroke-width="4" stroke-dasharray="8 12" fill="none" opacity=".7"/>
          <path d="M560 330 Q440 430 310 350" stroke="#c7d2fe" stroke-width="4" stroke-dasharray="8 12" fill="none" opacity=".7"/>
          <g class="billet"><rect x="-30" y="-17" width="60" height="34" rx="5" fill="#22c55e"/><circle cx="0" cy="0" r="10" fill="#bbf7d0"/></g>
          <g class="jeton"><circle cx="0" cy="0" r="17" fill="#facc15" stroke="#ca8a04" stroke-width="4"/><text x="0" y="6" font-size="16" font-weight="800" fill="#854d0e" text-anchor="middle">F</text></g>
          <!-- telephone mobile money -->
          <rect x="560" y="150" width="160" height="300" rx="26" fill="#1e1b4b"/>
          <rect x="574" y="176" width="132" height="250" rx="14" fill="#eef2ff"/>
          <rect x="586" y="190" width="108" height="40" rx="8" fill="#4f46e5"/>
          <text x="640" y="216" font-size="14" font-weight="800" fill="#fff" text-anchor="middle">Mobile money</text>
          <text x="640" y="262" font-size="13" fill="#4338ca" text-anchor="middle">Depot</text>
          <text x="640" y="292" font-size="24" font-weight="800" fill="#1e1b4b" text-anchor="middle">25 000 F</text>
          <g class="confirme"><rect x="590" y="320" width="100" height="40" rx="20" fill="#22c55e"/><text x="640" y="346" font-size="15" font-weight="800" fill="#fff" text-anchor="middle">Envoye ✓</text></g>
          <text x="640" y="398" font-size="12" fill="#6366f1" text-anchor="middle">Commission 250 F</text>
        </svg>
      }
      @case ('PRESENCE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <!-- borne : code QR qui change -->
          <rect x="80" y="110" width="250" height="360" rx="26" fill="#1e1b2e"/>
          <rect x="98" y="132" width="214" height="316" rx="14" fill="#faf5ff"/>
          <text x="205" y="162" font-size="15" font-weight="800" fill="#581c87" text-anchor="middle">Scannez pour pointer</text>
          <rect x="120" y="180" width="170" height="170" rx="10" fill="#fff"/>
          <g fill="#3b0764">
            <rect x="132" y="192" width="44" height="44" rx="5"/><rect x="234" y="192" width="44" height="44" rx="5"/><rect x="132" y="294" width="44" height="44" rx="5"/>
            <rect class="qr qr-1" x="190" y="196" width="14" height="14"/><rect class="qr qr-2" x="212" y="214" width="14" height="14"/>
            <rect class="qr qr-3" x="190" y="244" width="14" height="14"/><rect class="qr qr-1" x="222" y="244" width="14" height="14"/>
            <rect class="qr qr-2" x="252" y="252" width="14" height="14"/><rect class="qr qr-3" x="140" y="252" width="14" height="14"/>
            <rect class="qr qr-1" x="196" y="276" width="14" height="14"/><rect class="qr qr-3" x="236" y="290" width="14" height="14"/>
            <rect class="qr qr-2" x="264" y="300" width="14" height="14"/><rect class="qr qr-1" x="200" y="316" width="14" height="14"/>
            <rect class="qr qr-3" x="240" y="322" width="26" height="14"/>
          </g>
          <g fill="#fff"><rect x="142" y="202" width="24" height="24" rx="3"/><rect x="244" y="202" width="24" height="24" rx="3"/><rect x="142" y="304" width="24" height="24" rx="3"/></g>
          <rect x="120" y="370" width="170" height="10" rx="5" fill="#e9d5ff"/>
          <rect class="decompte" x="120" y="370" width="170" height="10" rx="5" fill="#9333ea"/>
          <text x="205" y="410" font-size="13" fill="#7e22ce" text-anchor="middle">Nouveau code dans 30 s</text>
          <!-- telephone qui scanne -->
          <path class="scan" d="M420 300 L300 200 L300 330Z" fill="#c084fc" opacity=".35"/>
          <g transform="rotate(-10 470 300)">
            <rect x="420" y="190" width="110" height="210" rx="20" fill="#1e1b2e"/>
            <rect x="430" y="210" width="90" height="170" rx="12" fill="#f3e8ff"/>
            <text x="475" y="260" font-size="13" font-weight="700" fill="#581c87" text-anchor="middle">PIN</text>
            <text x="475" y="288" font-size="20" font-weight="800" fill="#3b0764" text-anchor="middle" letter-spacing="3">••••••</text>
          </g>
          <g class="valide"><circle cx="540" cy="200" r="30" fill="#22c55e"/><path d="M525 200l10 10 20-22" stroke="#fff" stroke-width="7" fill="none" stroke-linecap="round" stroke-linejoin="round"/></g>
          <!-- horloge -->
          <circle cx="670" cy="150" r="62" fill="#faf5ff"/>
          <circle cx="670" cy="150" r="62" fill="none" stroke="#c084fc" stroke-width="6"/>
          <path d="M670 150v-34" stroke="#3b0764" stroke-width="6" stroke-linecap="round"/>
          <path class="aiguille" d="M670 150h40" stroke="#9333ea" stroke-width="4" stroke-linecap="round" style="transform-origin: 670px 150px"/>
          <circle cx="670" cy="150" r="6" fill="#3b0764"/>
          <!-- arrivees du jour -->
          <rect x="570" y="250" width="200" height="150" rx="14" fill="#fff" opacity=".96"/>
          <text x="590" y="280" font-size="15" font-weight="800" fill="#3b0764">Arrivees du jour</text>
          <g class="arrivee un"><circle cx="596" cy="306" r="8" fill="#22c55e"/><text x="612" y="311" font-size="14" fill="#1e1b2e">Kossi · 07:52</text></g>
          <g class="arrivee deux"><circle cx="596" cy="336" r="8" fill="#22c55e"/><text x="612" y="341" font-size="14" fill="#1e1b2e">Ama · 07:58</text></g>
          <g class="arrivee trois"><circle cx="596" cy="366" r="8" fill="#f59e0b"/><text x="612" y="371" font-size="14" fill="#1e1b2e">Yao · 08:16 (retard)</text></g>
          <!-- lieu et rayon GPS -->
          <circle class="onde" cx="430" cy="500" r="24" fill="none" stroke="#e9d5ff" stroke-width="4"/>
          <circle class="onde retard" cx="430" cy="500" r="24" fill="none" stroke="#e9d5ff" stroke-width="4"/>
          <path d="M430 500c0-26 26-40 26-66a26 26 0 0 0-52 0c0 26 26 40 26 66z" fill="#c084fc"/>
          <circle cx="430" cy="434" r="10" fill="#fff"/>
        </svg>
      }
      @case ('EXAMEN') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <!-- ordinateur : question a choix multiples et temps restant -->
          <rect x="110" y="110" width="440" height="290" rx="18" fill="#1f0a12"/>
          <rect x="126" y="126" width="408" height="258" rx="10" fill="#fff1f2"/>
          <circle cx="330" cy="118" r="4" fill="#fb7185"/>
          <text x="150" y="160" font-size="16" font-weight="800" fill="#881337">Question 7 / 20</text>
          <text x="510" y="160" font-size="14" font-weight="700" fill="#e11d48" text-anchor="end">12:40</text>
          <rect x="150" y="172" width="360" height="8" rx="4" fill="#fecdd3"/>
          <rect class="decompte" x="150" y="172" width="360" height="8" rx="4" fill="#e11d48"/>
          <text x="150" y="212" font-size="15" fill="#1f0a12">Quelle est la capitale du Togo ?</text>
          <g font-size="14" fill="#1f0a12">
            <rect x="150" y="228" width="360" height="30" rx="8" fill="#fff" stroke="#fecdd3" stroke-width="2"/>
            <circle cx="170" cy="243" r="7" fill="none" stroke="#fda4af" stroke-width="2"/><text x="186" y="248">Kara</text>
            <rect class="choisie" x="150" y="266" width="360" height="30" rx="8" fill="#ffe4e6" stroke="#e11d48" stroke-width="2"/>
            <circle cx="170" cy="281" r="7" fill="#e11d48"/><text x="186" y="286" font-weight="700">Lomé</text>
            <rect x="150" y="304" width="360" height="30" rx="8" fill="#fff" stroke="#fecdd3" stroke-width="2"/>
            <circle cx="170" cy="319" r="7" fill="none" stroke="#fda4af" stroke-width="2"/><text x="186" y="324">Sokodé</text>
            <rect x="150" y="342" width="360" height="30" rx="8" fill="#fff" stroke="#fecdd3" stroke-width="2"/>
            <circle cx="170" cy="357" r="7" fill="none" stroke="#fda4af" stroke-width="2"/><text x="186" y="362">Atakpamé</text>
          </g>
          <path d="M80 400h500l-34 36H114z" fill="#4c0519"/>
          <!-- surveillance par la camera -->
          <g class="flotte">
            <rect x="590" y="100" width="170" height="140" rx="14" fill="#fff" opacity=".96"/>
            <rect x="604" y="114" width="142" height="86" rx="8" fill="#1f0a12"/>
            <circle cx="675" cy="146" r="18" fill="#fda4af"/>
            <path d="M641 200c4-26 18-36 34-36s30 10 34 36z" fill="#fda4af"/>
            <circle class="clignote" cx="618" cy="126" r="5" fill="#ef4444"/>
            <text x="604" y="224" font-size="13" font-weight="700" fill="#881337">Surveillance active</text>
          </g>
          <!-- note obtenue -->
          <g class="apparait">
            <rect x="600" y="290" width="150" height="130" rx="14" fill="#fff" opacity=".96"/>
            <text x="675" y="322" font-size="14" fill="#9f1239" text-anchor="middle">Note</text>
            <text x="675" y="368" font-size="38" font-weight="800" fill="#1f0a12" text-anchor="middle">16/20</text>
            <rect x="635" y="384" width="80" height="24" rx="12" fill="#dcfce7"/>
            <text x="675" y="401" font-size="13" font-weight="700" fill="#15803d" text-anchor="middle">Admis</text>
          </g>
          <circle cx="680" cy="510" r="40" fill="#fda4af" opacity=".25"/>
        </svg>
      }
      @case ('PAIE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <g transform="translate(60 45) scale(.85)">
          <!-- bulletin de paie -->
          <g class="flotte">
            <rect x="100" y="80" width="320" height="420" rx="16" fill="#fffbeb"/>
            <rect x="100" y="80" width="320" height="64" rx="16" fill="#fde68a"/>
            <text x="124" y="112" font-size="20" font-weight="800" fill="#78350f">Bulletin de paie</text>
            <text x="124" y="134" font-size="13" fill="#92400e">Décembre 2026 · Kossi A.</text>
            <g font-size="14" fill="#292524">
              <text x="124" y="182">Salaire de base</text><text x="396" y="182" text-anchor="end">250 000</text>
              <text x="124" y="214">Prime de transport</text><text x="396" y="214" text-anchor="end">25 000</text>
              <text x="124" y="246">Heures supplémentaires</text><text x="396" y="246" text-anchor="end">12 000</text>
              <text x="124" y="286" fill="#b45309">CNSS salarié (4 %)</text><text x="396" y="286" text-anchor="end" fill="#b45309">− 11 480</text>
              <text x="124" y="318" fill="#b45309">IRPP</text><text x="396" y="318" text-anchor="end" fill="#b45309">− 18 500</text>
            </g>
            <line x1="124" y1="344" x2="396" y2="344" stroke="#fcd34d" stroke-width="2" stroke-dasharray="6 6"/>
            <text x="124" y="384" font-size="16" font-weight="800" fill="#78350f">Net à payer</text>
            <text class="clignote" x="396" y="384" font-size="22" font-weight="800" fill="#78350f" text-anchor="end">257 020 F</text>
            <g class="valide">
              <g transform="rotate(-12 330 450)">
                <rect x="270" y="428" width="120" height="44" rx="8" fill="none" stroke="#16a34a" stroke-width="4"/>
                <text x="330" y="458" font-size="22" font-weight="800" fill="#16a34a" text-anchor="middle">PAYÉ</text>
              </g>
            </g>
          </g>
          <!-- le salaire part sur le telephone -->
          <circle class="piece" cx="470" cy="330" r="14" fill="#fbbf24" stroke="#d97706" stroke-width="3"/>
          <circle class="piece retard" cx="500" cy="350" r="14" fill="#fbbf24" stroke="#d97706" stroke-width="3"/>
          <rect x="540" y="220" width="130" height="240" rx="22" fill="#1c1917"/>
          <rect x="552" y="244" width="106" height="194" rx="12" fill="#fef3c7"/>
          <text x="605" y="286" font-size="13" font-weight="700" fill="#92400e" text-anchor="middle">Mobile money</text>
          <g class="arrivee un">
            <circle cx="605" cy="330" r="22" fill="#22c55e"/>
            <path d="M594 330l8 8 14-16" stroke="#fff" stroke-width="5" fill="none" stroke-linecap="round" stroke-linejoin="round"/>
            <text x="605" y="382" font-size="16" font-weight="800" fill="#1c1917" text-anchor="middle">+ 257 020 F</text>
            <text x="605" y="404" font-size="12" fill="#78350f" text-anchor="middle">Salaire de décembre</text>
          </g>
          <!-- fin du mois -->
          <rect x="620" y="70" width="120" height="110" rx="14" fill="#fff"/>
          <rect x="620" y="70" width="120" height="32" rx="14" fill="#f59e0b"/>
          <text x="680" y="93" font-size="15" font-weight="800" fill="#fff" text-anchor="middle">DÉC.</text>
          <text x="680" y="158" font-size="44" font-weight="800" fill="#78350f" text-anchor="middle">31</text>
          </g>
        </svg>
      }
      @case ('COMPTABILITE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <!-- journal : chaque vente devient une ecriture equilibree -->
          <rect x="80" y="100" width="400" height="340" rx="16" fill="#ecfeff"/>
          <text x="104" y="138" font-size="19" font-weight="800" fill="#164e63">Journal des ventes</text>
          <rect x="330" y="118" width="128" height="26" rx="13" fill="#0e7490"/>
          <text x="394" y="136" font-size="12" font-weight="700" fill="#fff" text-anchor="middle">SYSCOHADA</text>
          <g font-size="12" font-weight="700" fill="#0e7490">
            <text x="104" y="176">COMPTE</text><text x="180" y="176">LIBELLÉ</text><text x="380" y="176" text-anchor="end">DÉBIT</text><text x="456" y="176" text-anchor="end">CRÉDIT</text>
          </g>
          <line x1="104" y1="188" x2="456" y2="188" stroke="#a5f3fc" stroke-width="2"/>
          <g font-size="14" fill="#083344">
            <g class="arrivee un"><text x="104" y="218">5711</text><text x="180" y="218">Caisse</text><text x="380" y="218" text-anchor="end">118 000</text></g>
            <g class="arrivee deux"><text x="104" y="252">701</text><text x="180" y="252">Ventes</text><text x="456" y="252" text-anchor="end">100 000</text></g>
            <g class="arrivee trois"><text x="104" y="286">4431</text><text x="180" y="286">TVA collectée</text><text x="456" y="286" text-anchor="end">18 000</text></g>
          </g>
          <line x1="104" y1="312" x2="456" y2="312" stroke="#a5f3fc" stroke-width="2"/>
          <g font-size="15" font-weight="800" fill="#164e63">
            <text x="104" y="342">Total</text><text x="380" y="342" text-anchor="end">118 000</text><text x="456" y="342" text-anchor="end">118 000</text>
          </g>
          <g class="valide"><circle cx="270" cy="392" r="22" fill="#22c55e"/><path d="M259 392l8 8 14-16" stroke="#fff" stroke-width="5" fill="none" stroke-linecap="round" stroke-linejoin="round"/></g>
          <!-- balance : debit = credit -->
          <rect x="636" y="120" width="8" height="190" fill="#cffafe"/>
          <path d="M600 316h80l-10-14h-60z" fill="#cffafe"/>
          <g class="balance" style="transform-origin: 640px 130px">
            <rect x="540" y="126" width="200" height="8" rx="4" fill="#cffafe"/>
            <path d="M548 134l-22 60M548 134l22 60M732 134l-22 60M732 134l22 60" stroke="#a5f3fc" stroke-width="2"/>
            <path d="M516 194h64q-4 22-32 22t-32-22z" fill="#67e8f9"/>
            <path d="M700 194h64q-4 22-32 22t-32-22z" fill="#67e8f9"/>
            <text x="548" y="240" font-size="13" font-weight="700" fill="#cffafe" text-anchor="middle">Débit</text>
            <text x="732" y="240" font-size="13" font-weight="700" fill="#cffafe" text-anchor="middle">Crédit</text>
          </g>
          <circle cx="640" cy="126" r="9" fill="#ecfeff"/>
          <!-- resultat du mois -->
          <rect x="530" y="350" width="230" height="150" rx="14" fill="#fff" opacity=".96"/>
          <text x="550" y="378" font-size="14" font-weight="800" fill="#164e63">Résultat</text>
          <g fill="#0891b2">
            <rect class="pousse" x="556" y="410" width="26" height="70" rx="4"/>
            <rect class="pousse un" x="598" y="430" width="26" height="50" rx="4"/>
            <rect class="pousse deux" x="640" y="400" width="26" height="80" rx="4"/>
            <rect class="pousse trois" x="682" y="390" width="26" height="90" rx="4" fill="#22c55e"/>
          </g>
          <line x1="550" y1="482" x2="740" y2="482" stroke="#a5f3fc" stroke-width="2"/>
        </svg>
      }
      @case ('ECOLE') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <circle cx="110" cy="100" r="40" fill="#fde68a" opacity=".85"/>
          <rect x="0" y="470" width="800" height="100" fill="#1a2e05"/>
          <!-- l'ecole -->
          <rect x="90" y="270" width="320" height="200" fill="#f7fee7"/>
          <path d="M70 280L250 180L430 280Z" fill="#65a30d"/>
          <rect x="246" y="96" width="5" height="92" fill="#ecfccb"/>
          <path class="flotte" d="M251 98h50l-12 14 12 14h-50z" fill="#facc15"/>
          <circle cx="250" cy="238" r="20" fill="#fff" stroke="#65a30d" stroke-width="4"/>
          <path d="M250 226v12l8 6" stroke="#3f6212" stroke-width="3" fill="none" stroke-linecap="round"/>
          <g fill="#bef264">
            <rect x="116" y="300" width="56" height="44" rx="4"/><rect x="188" y="300" width="56" height="44" rx="4"/><rect x="256" y="300" width="56" height="44" rx="4"/><rect x="328" y="300" width="56" height="44" rx="4"/>
            <rect x="116" y="370" width="56" height="44" rx="4"/><rect x="328" y="370" width="56" height="44" rx="4"/>
          </g>
          <rect x="216" y="380" width="68" height="90" rx="6" fill="#3f6212"/>
          <g transform="translate(0 30)">
          <!-- bulletin trimestriel -->
          <g class="flotte">
            <rect x="470" y="80" width="280" height="240" rx="16" fill="#fff" opacity=".97"/>
            <text x="494" y="114" font-size="17" font-weight="800" fill="#365314">Bulletin · 1er trimestre</text>
            <text x="494" y="136" font-size="13" fill="#4d7c0f">Ama K. · 3e A</text>
            <g font-size="14" fill="#1a2e05">
              <g class="arrivee un"><text x="494" y="172">Mathématiques</text><text x="726" y="172" text-anchor="end" font-weight="700">15</text></g>
              <g class="arrivee deux"><text x="494" y="202">Français</text><text x="726" y="202" text-anchor="end" font-weight="700">13,5</text></g>
              <g class="arrivee trois"><text x="494" y="232">SVT</text><text x="726" y="232" text-anchor="end" font-weight="700">16</text></g>
            </g>
            <line x1="494" y1="250" x2="726" y2="250" stroke="#d9f99d" stroke-width="2"/>
            <text x="494" y="284" font-size="16" font-weight="800" fill="#365314">Moyenne 14,8</text>
            <text x="726" y="284" font-size="14" font-weight="700" fill="#4d7c0f" text-anchor="end">Rang 3e / 42</text>
          </g>
          <!-- message aux parents -->
          <g class="apparait">
            <rect x="480" y="360" width="270" height="92" rx="16" fill="#fff" opacity=".97"/>
            <circle cx="518" cy="406" r="20" fill="#22c55e"/>
            <path d="M509 406l7 7 12-14" stroke="#fff" stroke-width="4" fill="none" stroke-linecap="round" stroke-linejoin="round"/>
            <text x="550" y="398" font-size="14" font-weight="800" fill="#1a2e05">Message aux parents</text>
            <text x="550" y="420" font-size="13" fill="#4d7c0f">Ama est présente · 07:45</text>
          </g>
          </g>
        </svg>
      }
      @case ('HOTEL') {
        <svg viewBox="0 0 800 600" aria-hidden="true">
          <circle cx="680" cy="90" r="34" fill="#fef3c7"/>
          <circle cx="694" cy="80" r="30" fill="#1e3a5f"/>
          <g fill="#fde68a">
            <circle class="clignote" cx="460" cy="70" r="3"/><circle class="clignote" cx="560" cy="120" r="2.5"/><circle class="clignote" cx="90" cy="90" r="3"/><circle class="clignote" cx="420" cy="140" r="2"/>
          </g>
          <rect x="0" y="480" width="800" height="90" fill="#0f172a"/>
          <!-- l'hotel : les chambres s'allument -->
          <rect x="110" y="150" width="280" height="330" rx="6" fill="#1e293b"/>
          <rect x="170" y="116" width="160" height="40" rx="8" fill="#0f172a" stroke="#fcd34d" stroke-width="3"/>
          <text x="250" y="144" font-size="20" font-weight="800" fill="#fcd34d" text-anchor="middle" letter-spacing="4">HÔTEL</text>
          @for (rangee of [0, 1, 2, 3, 4]; track rangee) {
            @for (col of [0, 1, 2, 3]; track col) {
              <rect [attr.x]="134 + col * 62" [attr.y]="176 + rangee * 52" width="44" height="32" rx="4" fill="#fde68a"
                    [class.allume]="(rangee + col) % 3 === 0" [class.allume-2]="(rangee + col) % 3 === 1" [class.allume-3]="(rangee + col) % 3 === 2"/>
            }
          }
          <path d="M200 432h100l14 16H186z" fill="#fcd34d"/>
          <rect x="220" y="448" width="60" height="32" fill="#fef3c7"/>
          <!-- carte-cle -->
          <g class="flotte">
            <g transform="rotate(-8 540 190)">
              <rect x="450" y="140" width="190" height="112" rx="14" fill="#fcd34d"/>
              <rect x="450" y="164" width="190" height="18" fill="#92400e" opacity=".5"/>
              <text x="470" y="222" font-size="22" font-weight="800" fill="#451a03">Ch. 101</text>
              <text x="470" y="240" font-size="12" fill="#78350f">Suite · 2 nuits</text>
              <circle cx="608" cy="222" r="14" fill="none" stroke="#451a03" stroke-width="3"/>
            </g>
          </g>
          <!-- reservation confirmee -->
          <rect x="450" y="300" width="300" height="160" rx="16" fill="#fff" opacity=".97"/>
          <text x="474" y="334" font-size="16" font-weight="800" fill="#0f172a">Réservation RES-0024</text>
          <g font-size="14" fill="#334155">
            <text x="474" y="364">Arrivée 22/12 · 14:00</text>
            <text x="474" y="388">Départ 24/12 · 12:00</text>
            <text x="474" y="420" font-weight="700" fill="#0f172a">Note : 105 000 F</text>
          </g>
          <g class="valide">
            <rect x="624" y="398" width="104" height="30" rx="15" fill="#dcfce7"/>
            <text x="676" y="418" font-size="13" font-weight="800" fill="#15803d" text-anchor="middle">Confirmée</text>
          </g>
        </svg>
      }
    }
  `,
  styles: `
    :host { display: block; width: 100%; height: 100%; }
    svg { width: 100%; height: 100%; display: block; overflow: visible; font-family: inherit; }
    * { transform-box: fill-box; }

    /* Commun */
    .route { animation: route 1.1s linear infinite; }
    @keyframes route { to { stroke-dashoffset: -80; } }
    .flotte { animation: flotte 3s ease-in-out infinite; }
    @keyframes flotte { 50% { transform: translateY(-8px); } }
    .onde { transform-origin: center; animation: onde 2.4s ease-out infinite; }
    .onde.retard { animation-delay: 1.2s; }
    @keyframes onde { from { transform: scale(1); opacity: .9; } to { transform: scale(4); opacity: 0; } }
    .apparait { animation: apparait 7s ease-in-out infinite; }
    @keyframes apparait { 0%, 30% { opacity: 0; transform: translateY(10px); } 40%, 90% { opacity: 1; transform: none; } 100% { opacity: 0; } }

    /* Parc */
    .cahot { animation: cahot .5s ease-in-out infinite alternate; }
    @keyframes cahot { to { transform: translateY(-3px); } }
    .roue { transform-box: view-box; animation: roue .6s linear infinite; }
    @keyframes roue { to { transform: rotate(360deg); } }
    .progression { transform-origin: left center; animation: progression 7s ease-in-out infinite; }
    @keyframes progression { from { transform: scaleX(.15); } to { transform: scaleX(1); } }

    /* Point de vente */
    .glisse { animation: glisse 3.5s ease-in-out infinite; }
    @keyframes glisse { 0% { transform: translateX(0); opacity: 0; } 10% { opacity: 1; } 45%, 70% { transform: translateX(150px); opacity: 1; } 85%, 100% { transform: translateX(150px); opacity: 0; } }
    .faisceau { animation: faisceau 3.5s steps(1) infinite; }
    @keyframes faisceau { 0%, 44% { opacity: 0; } 45%, 62% { opacity: .6; } 63%, 100% { opacity: 0; } }
    .ligne-ajoutee { animation: ligne 3.5s ease-out infinite; }
    @keyframes ligne { 0%, 55% { opacity: 0; transform: translateX(-8px); } 65%, 100% { opacity: 1; transform: none; } }
    .clignote { animation: clignote 3.5s ease-in-out infinite; }
    @keyframes clignote { 0%, 60% { opacity: .55; } 70%, 100% { opacity: 1; } }
    .ticket { transform-box: view-box; animation: ticket 3.5s ease-out infinite; }
    @keyframes ticket { 0%, 65% { transform: scaleY(0); } 90%, 100% { transform: scaleY(1); } }
    .piece { transform-origin: center; animation: piece 3.5s ease-out infinite; }
    .piece.retard { animation-delay: .25s; }
    @keyframes piece { 0%, 70% { transform: translateY(0); opacity: 0; } 78% { opacity: 1; } 100% { transform: translateY(-70px); opacity: 0; } }

    /* Marketplace */
    .bouton-pulse { transform-origin: center; animation: pulse 7s ease-in-out infinite; }
    @keyframes pulse { 0%, 6% { transform: scale(1); } 10% { transform: scale(.92); } 14%, 100% { transform: scale(1); } }
    .colis-vole { animation: vole 7s ease-in-out infinite; }
    @keyframes vole { 0%, 12% { transform: translate(0, 0); opacity: 0; } 16% { opacity: 1; } 28% { transform: translate(80px, 110px); opacity: 1; } 32%, 100% { transform: translate(80px, 110px); opacity: 0; } }
    .moto { animation: moto 7s ease-in-out infinite; }
    @keyframes moto { 0%, 28% { transform: translateX(0); } 70%, 100% { transform: translateX(210px); } }
    .livre { transform-origin: center; animation: livre 7s ease-out infinite; }
    @keyframes livre { 0%, 70% { transform: scale(0); } 78% { transform: scale(1.15); } 84%, 100% { transform: scale(1); } }

    /* Agences */
    .billet { offset-path: path('M310 290 Q440 150 560 250'); offset-rotate: 0deg; animation: trajet 3.5s ease-in-out infinite; }
    .jeton { offset-path: path('M560 330 Q440 430 310 350'); offset-rotate: 0deg; animation: trajet 3.5s ease-in-out infinite 1.75s; }
    @keyframes trajet { 0% { offset-distance: 0%; opacity: 0; } 10% { opacity: 1; } 80% { opacity: 1; } 100% { offset-distance: 100%; opacity: 0; } }
    .confirme { transform-origin: center; animation: confirme 3.5s ease-out infinite; }
    @keyframes confirme { 0%, 75% { transform: scale(.6); opacity: 0; } 85%, 100% { transform: scale(1); opacity: 1; } }
    .solde-cash { transform-origin: left center; animation: cash 3.5s ease-in-out infinite; }
    .solde-virtuel { transform-origin: left center; animation: virtuel 3.5s ease-in-out infinite; }
    @keyframes cash { 0%, 100% { transform: scaleX(.75); } 50% { transform: scaleX(.45); } }
    @keyframes virtuel { 0%, 100% { transform: scaleX(.4); } 50% { transform: scaleX(.7); } }

    /* Presence */
    .qr { animation: qr 3s steps(1) infinite; }
    .qr-2 { animation-delay: 1s; }
    .qr-3 { animation-delay: 2s; }
    @keyframes qr { 0%, 49% { opacity: 1; } 50%, 100% { opacity: .1; } }
    .decompte { transform-origin: left center; animation: decompte 7s linear infinite; }
    @keyframes decompte { from { transform: scaleX(1); } to { transform: scaleX(0); } }
    .scan { animation: scan 2.4s ease-in-out infinite; }
    @keyframes scan { 0%, 100% { opacity: .1; } 50% { opacity: .45; } }
    .valide { transform-origin: center; animation: valide 7s ease-out infinite; }
    @keyframes valide { 0%, 30% { transform: scale(0); } 36% { transform: scale(1.2); } 42%, 100% { transform: scale(1); } }
    .aiguille { transform-box: view-box; animation: roue 7s linear infinite; }
    .arrivee { opacity: 0; animation: arrivee 7s ease-out infinite; }
    .arrivee.deux { animation-delay: .6s; }
    .arrivee.trois { animation-delay: 1.2s; }
    @keyframes arrivee { 0%, 35% { opacity: 0; transform: translateX(-10px); } 45%, 95% { opacity: 1; transform: none; } 100% { opacity: 0; } }

    /* Examen */
    .choisie { animation: clignote 3.5s ease-in-out infinite; }

    /* Comptabilite */
    .balance { transform-box: view-box; animation: balance 4s ease-in-out infinite; }
    @keyframes balance { 0% { transform: rotate(-7deg); } 35%, 100% { transform: rotate(0); } }
    .pousse { transform-origin: bottom center; animation: pousse 4s ease-out infinite; }
    .pousse.un { animation-delay: .2s; } .pousse.deux { animation-delay: .4s; } .pousse.trois { animation-delay: .6s; }
    @keyframes pousse { 0% { transform: scaleY(0); } 40%, 100% { transform: scaleY(1); } }

    /* Hotel */
    .allume, .allume-2, .allume-3 { animation: allume 6s steps(1) infinite; }
    .allume-2 { animation-delay: 2s; }
    .allume-3 { animation-delay: 4s; }
    @keyframes allume { 0%, 45% { opacity: 1; } 46%, 100% { opacity: .18; } }

    @media (prefers-reduced-motion: reduce) {
      * { animation: none !important; }
      .arrivee, .ligne-ajoutee, .confirme, .valide, .livre { opacity: 1; transform: none; }
      .ticket, .pousse, .balance { transform: none; }
      .allume, .allume-2, .allume-3 { opacity: 1; }
    }
  `
})
export class SceneModule {
  readonly code = input.required<string>();
}
