# Avto Dnevnik (Android)

[English](README.md) · **Slovenščina**

Dnevnik vzdrževanja avtomobila. Vozilo dodate z VIN številko, s fotografijo prometnega dovoljenja ali ročno.
Servisne naloge in račune slikate, aplikacija pa iz njih sestavi zgodovino (kaj je bilo zamenjano, kdaj in pri koliko km),
vas opomni na naslednji servis, pnevmatike, registracijo in zavarovanje ter poišče odpoklice in znane težave vašega modela.
Skenirate lahko zavarovalno polico in ob nesreči ali škodi preverite, ali vas krije.
Z vmesnikom OBD (ELM327, Carly, Vgate, OBDLink ...) prebere kode napak, pripravljenost za tehnični pregled in podatke motorja v živo.

Večina funkcij je **brezplačna in brez API ključa**. Ključ za Claude ali ChatGPT je neobvezen in izboljša branje dokumentov.

Jeziki aplikacije: slovenščina, angleščina, nemščina in španščina (Nastavitve → Jezik; privzeto jezik telefona). Barve: zelena (svetla ali temna kot telefon), bela ali siva (Nastavitve → Barve).

## Posnetki zaslona

<table>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/vehicles-dark.webp"><img src="docs/screenshots/vehicles.webp" width="240" alt="Moja vozila"></picture><br><sub>Moja vozila</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/reminders-dark.webp"><img src="docs/screenshots/reminders.webp" width="240" alt="Stanje: servis, zavarovanje, kilometri"></picture><br><sub>Stanje: servis, zavarovanje, kilometri</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/history-dark.webp"><img src="docs/screenshots/history.webp" width="240" alt="Servisna zgodovina"></picture><br><sub>Servisna zgodovina</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/issues-dark.webp"><img src="docs/screenshots/issues.webp" width="240" alt="Odpoklici in znane težave"></picture><br><sub>Odpoklici in znane težave</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/data-dark.webp"><img src="docs/screenshots/data.webp" width="240" alt="Podatki o vozilu"></picture><br><sub>Podatki o vozilu</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/new-vehicle-dark.webp"><img src="docs/screenshots/new-vehicle.webp" width="240" alt="Novo vozilo: VIN ali fotografija"></picture><br><sub>Novo vozilo: VIN ali fotografija</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-overview-dark.webp"><img src="docs/screenshots/obd-overview.webp" width="240" alt="Diagnostika OBD: kode napak"></picture><br><sub>Diagnostika OBD: kode napak</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-live-dark.webp"><img src="docs/screenshots/obd-live.webp" width="240" alt="OBD v živo"></picture><br><sub>OBD v živo</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-history-dark.webp"><img src="docs/screenshots/obd-history.webp" width="240" alt="Zgodovina meritev OBD"></picture><br><sub>Zgodovina meritev OBD</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/insurance-dark.webp"><img src="docs/screenshots/insurance.webp" width="240" alt="Zavarovalna polica"></picture><br><sub>Zavarovalna polica</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/insurance-check-dark.webp"><img src="docs/screenshots/insurance-check.webp" width="240" alt="Ali me polica krije?"></picture><br><sub>Ali me polica krije?</sub></td>
<td></td>
</tr>
</table>

Posnetki so narejeni s preizkusnimi podatki, v angleški različici aplikacije. Na telefonu s temnim načinom se pokažejo temni posnetki.

## Namestitev

Spletna stran z gumbom za prenos: **https://muri26-prog.github.io/AutoDiary/**

Neposredna povezava na APK: https://github.com/muri26-prog/AutoDiary/releases/download/latest/AvtoDnevnik.apk

Odprite preneseno datoteko in dovolite *Namestitev neznanih aplikacij* za brskalnik. Potreben je Android 8.0 ali novejši.
APK je podpisan s stalnim ključem, zato se nova različica namesti čez staro in podatki ostanejo.
Vse izdaje: https://github.com/muri26-prog/AutoDiary/releases/tag/latest

## Kaj zna

### Vozilo in VIN

| Funkcija | Vir | Ključ |
|---|---|---|
| Preverjanje VIN: proizvajalec, država, letnik, kontrolna številka, pomen vsakega znaka | Na telefonu | Ne |
| Model in generacija iz VIN za VW, Audi, Škoda, Seat in Mercedes-Benz (npr. "Golf VII (5G)", "C-razred (204)") | Na telefonu | Ne |
| Gumb **Pridobi podatke**: model, motor, menjalnik, varnostna oprema, tovarna, ocene varnosti (zvezdice), opis generacije in slika | NHTSA vPIC, NHTSA ocene varnosti, Wikipedia | Ne |
| Slika vozila: samodejno, takoj ko sta vpisana znamka in model, slika prave generacije glede na letnik (npr. Golf Mk7, Octavia 5E) | Wikipedia | Ne |
| **Spletni dekoderji** (vindecoder.pl, VINDecoderz, carVertical, Vincario): stran se odpre v aplikaciji, VIN se vpiše sam in rezultat se prevzame. Rezervno: kopiraj in **Prilepi rezultat** | Vgrajen brskalnik | Ne |
| Branje prometnega dovoljenja ali VIN tablice s fotografije: VIN, znamka, model, datumi, motor (P.5), moč, prostornina, gorivo, emisijski razred (V.9), CO2, mase, homologacija (K), barva, sedeži | Prepoznava besedila na telefonu (ML Kit) | Ne |
| Natančnejše branje dokumentov in podatki, ki jih brezplačni viri nimajo (olje, pnevmatike, oznaka menjalnika ...) | Claude ali ChatGPT s spletnim iskanjem | Da |

### Servisna zgodovina

| Funkcija | Vir | Ključ |
|---|---|---|
| Skeniranje servisnega naloga, računa, potrdila vulkanizerja ali zapisnika tehničnega pregleda (foto ali PDF, več strani): datum, km, številka dokumenta, skupni znesek, **vsaka vrstica** s količino in zneskom (tudi neznani deli, potrošni material in ročno dopisano delo), opozorilo, ko se vrstice ne seštejejo | Na telefonu (ML Kit) | Ne |
| Skener dokumentov: najde robove strani, jo poravna in odstrani sence pred branjem (sicer aplikacija za kamero) | Storitve Google Play, na telefonu | Ne |
| Natančno branje: posamezna dela, cene, priporočila servisa | Claude ali ChatGPT | Da |
| Zgodovina po vozilu, filter po vrsti dela, stroški, shranjene slike dokumentov | Na telefonu | Ne |

### Opomniki

| Funkcija | Vir | Ključ |
|---|---|---|
| Intervali po km in času (olje, filtri, jermen, zavorna tekočina ...), naslednji servis z naloga, priporočila servisa | Na telefonu, dnevno obvestilo | Ne |
| Registracija, zavarovanje, sezonska menjava pnevmatik (zimska oprema v Sloveniji od 15. 11. do 15. 3.) | Na telefonu | Ne |
| Opozorilo ob novem odpoklicu in ko vozilo doseže km, pri katerih se znana težava pogosto pojavi | Na telefonu | Ne |
| Intervali proizvajalca za točen model in motor | Claude ali ChatGPT s spletnim iskanjem | Da |
| Dodaj opomnik v koledar | Koledar telefona | Ne |
| Pri vsakem opomniku: **Zgodovina** prejšnjih vnosov za to delo (tap odpre zapis) in **Dodaj vnos** z že izbranim delom | Na telefonu | Ne |

### Odpoklici in znane težave (zavihek *Težave*)

| Funkcija | Vir | Ključ |
|---|---|---|
| **Evropski odpoklici**: ujemanje po številki homologacije (polje K) ali po znamki, modelu in obdobju izdelave; opis nevarnosti, ukrep, zajeta vozila, povezava na proizvajalca | EU Safety Gate (Evropska komisija) | Ne |
| Ameriški odpoklici | NHTSA (ZDA) | Ne |
| **Znane težave po kilometrih**: pritožbe lastnikov, združene po okvari, z običajnim razponom km in primeri prijav | NHTSA (ZDA) | Ne |
| Povezave na forume (slovenski, motor-talk, Reddit), TÜV, ADAC, KBA | Brskalnik | Ne |
| Povzetek forumov in evropskih virov | Claude ali ChatGPT s spletnim iskanjem | Da |

### Diagnostika OBD (vmesnik v vtičnici OBD)

| Funkcija | Vir | Ključ |
|---|---|---|
| Povezava z vmesniki **ELM327** prek Bluetootha, Bluetootha LE in Wi-Fi; izbira modela v nastavitvah: Carly, Vgate iCar Pro / vLinker, OBDLink, Veepeak, Konnwei, Carista, splošni ELM327 | Vmesnik | Ne |
| **Kode napak** (shranjene, čakajoče, trajne) z opisom, pogostimi vzroki in okvirno ceno popravila, posnetek stanja ob napaki | Vmesnik, zbirka OBDex (9.533 kod, v angleščini) | Ne |
| **Pripravljenost za tehnični pregled** (samodiagnostični testi), lučka motorja, km in čas od brisanja napak | Vmesnik | Ne |
| **Pomnilnik napak enot** (UDS) motorja in menjalnika pri avtih s CAN: kode proizvajalca in napake, ki trenutno niso aktivne, vsaka s stanjem (aktivna, shranjena, čakajoča, zgodovina) | Vmesnik | Ne |
| **Samotesti komponent** (Mode 06): rezultati z mejami, neuspeli testi in vrednosti blizu meje (katalizator, lambda sonde, EGR, turbina, DPF …), izpadi vžiga po cilindrih; kako pogosto se testi zaključijo (IUPR) | Vmesnik | Ne |
| **Analiza**: akumulator in polnjenje, pregrevanje ali termostat, mešanica goriva, filter trdnih delcev, nedavno izbrisane napake (pri nakupu rabljenega vozila), neujemanje km in VIN, povezava kod z znanimi težavami modela | Na telefonu | Ne |
| **Nadzorna plošča v živo**: vrtljaji, hitrost, temperature, poraba, turbo, akumulator, korekcije goriva, lambda, katalizator, DPF … (kolikor jih avto sporoča), z min. in maks. | Vmesnik | Ne |
| Programska oprema krmilne enote (CAL ID, CVN), standard OBD, gorivo; zgodovina meritev: ponavljajoče se kode, starejše napake, ki jih ni več, napake, izbrisane med branji, upadanje napetosti akumulatorja | Vmesnik | Ne |
| Preizkus brez vmesnika (izmišljeni podatki) | Na telefonu | Ne |

### Zavarovalna polica

| Funkcija | Vir | Ključ |
|---|---|---|
| Skeniranje police in pogojev (fotografije ali PDF zavarovalnice): zavarovalnica, številka police, trajanje, premija, bonus, registrska številka, VIN, telefon za prijavo škode in asistenco, kritja s franšizo | Na telefonu (ML Kit) | Ne |
| **Ali me polica krije?**: izberete, kaj se je zgodilo (sam kriv, kriv drug voznik, neznan povzročitelj ali parkirišče, vandalizem, toča in vihar, steklo, kraja, požar, divjad, kuna, poškodbe, okvara, pnevmatike), in vidite, katero kritje plača, franšizo in odlomke iz pogojev | Na telefonu | Ne |
| Iskanje po polici in pogojih (šumniki in končnice niso pomembni) | Na telefonu | Ne |
| Gumba za klic asistence in prijavo škode, koraki po nesreči (evropsko poročilo) | Na telefonu | Ne |
| Slovenske zavarovalnice po imenu, starem imenu in znamki: Triglav, Sava, Generali (tudi Adriatic Slovenica), WIZ (Generali), GRAWE, Groupama, Allianz, Wiener Städtische, Merkur; imena produktov, kot so AO plus, Kasko elite ali Flexi kasko | Na telefonu | Ne |
| **Vprašaj AI v brskalniku**: aplikacija sestavi vprašanje z zavarovalnico, produktom, trajanjem, premijo, kritji, franšizo, škodo in odlomki iz pogojev (brez imen, številke police, registrske številke in VIN), ga preverite, nato se odpre v ChatGPT ali Claude ali pošlje drugi aplikaciji | Spletna stran ChatGPT ali Claude | Ne |
| Izključitve in obveznosti iz pogojev; vprašanje s svojimi besedami ("na parkirišču je na pokrov motorja padla veja") z odgovorom iz vaše police, odločilnim členom in navodili | Claude ali ChatGPT | Da |

### Drugo

- Varnostna kopija: izvoz in uvoz JSON (Nastavitve).
- Izbira umetne inteligence: Claude (Anthropic) ali ChatGPT (OpenAI), z lastnim ključem in modelom.
- Jezik: slovenščina, English, Deutsch, Español ali jezik telefona. Prevodi so v `carcore/src/main/resources/i18n/strings.tsv`.

## Uporaba

1. **Dodaj vozilo**:
   - vpišite VIN in tapnite **Pridobi podatke**, ali
   - slikajte prometno dovoljenje ali VIN tablico in tapnite **Preberi podatke na telefonu (brezplačno)**.

   Za več podatkov tapnite **Spletni dekoderji**. Preverite polja in tapnite **Shrani vozilo**.
   Prometno dovoljenje lahko kasneje znova skenirate v zavihku **Podatki**: prebrani podatki se odprejo v urejanju, slike pa ostanejo shranjene pri vozilu.
2. **Nov vnos → Skeniraj servisni nalog / račun**: slikajte vse strani ali izberite PDF, nato tapnite
   **Preberi na telefonu (brezplačno)** ali **Preberi s Claude/ChatGPT**. Preverite podatke in tapnite **Shrani v zgodovino**.
3. Zavihek **Stanje** pokaže, kaj je zapadlo ali bo kmalu na vrsti. Iz zapisov aplikacija oceni letno kilometrino
   in napove, kdaj bo dosežen interval po km. Stanje števca občasno vpišite ročno.
   Pri avtih, starejših od 8 let, ni opomnika "redni servis"; olje, filtri, jermeni in ostala dela imajo svoje.
   Zavihek je razdeljen na Kilometri, Servis in vzdrževanje, Zavarovanje in registracija ter Odpoklici in znane težave; rubriko odprete s tapom.
   **Skrij** odstrani opomnik, ki ga ne potrebujete; najdete ga pod **Skrita opravila**, kjer ga **Pokaži znova** vrne.
4. Zavihek **Težave → Preveri brezplačno** poišče odpoklice in znane težave. Kartico tapnite za podrobnosti.
   Prvo preverjanje prenese evropsko bazo (približno 5 MB, do 1 minute), naslednja prenesejo le nove tedne.
5. Zavihek **Podatki** prikaže vse zbrane podatke o vozilu po virih. **Servisni intervali** se lahko spremenijo ročno
   ali poiščejo z AI. Ročno nastavljeni intervali imajo vedno prednost.
6. **Zavarovanje**: na vozilu tapnite kartico **Zavarovanje**, nato **Skeniraj polico**. Slikajte stran police s kritji
   in, če jih imate, pogoje, ali izberite PDF. Preverite kritja in franšizo ter tapnite **Shrani polico**.
   Ob nesreči kartico odprite znova: **Ali me polica krije?** pokaže, katero kritje plača, gumba pa pokličeta asistenco ali prijavo škode.
   Preverjanje je informativno; odloči zavarovalnica.
7. **Diagnostika OBD** (zavihek **Diagnostika** pri vozilu):
   - V **Nastavitve → Vmesnik OBD** izberite model vmesnika, nato **Izberi** in napravo Bluetooth (ali vpišite naslov Wi-Fi).
     Klasične vmesnike Bluetooth najprej seznanite v nastavitvah telefona, vmesnike Bluetooth LE aplikacija poišče sama.
   - Vmesnik vtaknite v vtičnico OBD (običajno pod volanom) in vklopite kontakt.
   - Na vozilu tapnite ikono čipa ali kartico **Diagnostika OBD** in nato **Poveži**. Branje traja 10 do 30 sekund,
     meritev se shrani v zgodovino, stanje km in VIN pa se dopolnita pri vozilu.
   - Zavihek **V živo** prikazuje podatke motorja, dokler je odprt. Brez vmesnika izberite **Preizkus brez vmesnika**.

## Kako se izračunajo opomniki

- Za vsako vrsto dela se vzame zadnji zapis in interval (km ali meseci, kar nastopi prej).
  Status: *Zapadlo*, *Kmalu* (privzeto 30 dni ali 1.500 km), *Preveri*, *V redu*, *Ni podatka*.
- Če dela ni v zgodovini, vozilo pa je že čez interval (po km ali starosti), je status *Preveri*.
- Pnevmatike: opomnik za zimske od 15. 10., za letne od 15. 3. Za celoletne pnevmatike ga izklopite pri vozilu.

## Zasebnost in stroški

Pravilnik o zasebnosti: https://muri26-prog.github.io/AutoDiary/zasebnost.html

- Vsi podatki in skenirane strani so samo na telefonu, v zasebnem prostoru aplikacije.
- Brezplačni viri (NHTSA, EU Safety Gate, Wikipedia, spletni dekoderji) prejmejo le VIN ali znamko, model in letnik.
- Slike dokumentov se pošljejo ponudniku AI (Anthropic ali OpenAI) samo, ko tapnete gumb za branje z AI.
  Pri zavarovalni polici tudi, ko vprašate, ali je škoda krita: takrat se pošljejo strani police in vaš opis.
- Stroški AI gredo na vaš račun pri ponudniku. Uporabite ločen ključ in nastavite omejitev porabe.
- API ključ je shranjen samo na telefonu in ni del APK.
- Podatki iz vmesnika OBD gredo neposredno na telefon (Bluetooth ali Wi-Fi vmesnika) in se ne pošljejo nikamor.

## Omejitve

- **Vedno preverite prebrane podatke** pred shranjevanjem: prepoznava besedila in AI se pri slabi sliki lahko zmotita.
- **Ali odpoklic velja za vaše vozilo, potrdi pooblaščeni servis po VIN.** Ujemanje po imenu modela je lahko preširoko,
  kadar akcija ne navaja obdobja izdelave. Natančnejše je z izpolnjenim poljem K (homologacija).
- **Pritožbe lastnikov (NHTSA) veljajo za ameriški trg.** Modeli, ki tam niso bili prodajani (Škoda, Renault, Peugeot,
  Opel, Dacia ...), nimajo pritožb. Km so prebrani iz besedila lastnikov, zato so razponi okvirni.
- Opisi odpoklicev in pritožb so v angleščini, kot v izvornih bazah.
- Oznaka motorja, emisijski razred in mase evropskih vozil niso zapisani v VIN: preberite jih s prometnega dovoljenja.
- Pri Fordu (Evropa) VIN ne razkrije modela; letnik iz VIN je pri nekaterih znamkah le ocena.
- Spletni dekoderji nimajo javnega API-ja. Če stran spremeni obrazec, VIN vpišite sami (je že kopiran).
  Preverite pogoje uporabe posamezne strani.
- Splošni privzeti intervali niso podatki proizvajalca.
- **OBD bere predvsem standardne podatke (SAE J1979)**: kode motorja in emisij, samoteste in podatke v živo; pri avtih
  s CAN tudi pomnilnik napak motorja in menjalnika (UDS), kode proizvajalca pa nimajo opisa. ABS, zračne blazine,
  servisni interval in kodiranje niso del standarda; to ponujajo plačljive aplikacije s
  tovarniškimi zbirkami (npr. Carly). Aplikacija napak ne briše in v avtu ničesar ne spreminja.
- **Carly** uradno podpira samo svojo aplikacijo. Deluje le, če se vmesnik odzove kot ELM327; to pokaže prvi poskus povezave.
- Stanje števca km prek OBD sporočajo predvsem vozila od leta 2019 naprej.
- Izvoz JSON ne vsebuje skeniranih slik.

## Razvoj

Potrebujete Android SDK (API 36) in JDK 17.

```bash
./gradlew :carcore:test :carlog:assembleDebug
# APK: carlog/build/outputs/apk/debug/carlog-debug.apk
```

Vsak push na GitHub zažene CI (`.github/workflows/android.yml`): testi, gradnja in objava APK v izdajo `latest`.
Podpisni ključ je v `signing/`, geslo v GitHub skrivnosti `SIGNING_PASSWORD`.

```
carcore/   Čisti Kotlin/JVM, testi brez Androida
  Model.kt       Vozilo, zapis, dela, kategorije, privzeti intervali
  Vin.kt         Dekodiranje VIN brez povezave, kode modelov VW/Audi/Škoda/Seat/Mercedes
  Vpic.kt        Spletna baza VIN (NHTSA vPIC)
  VehicleData.kt Zbiranje podatkov iz VIN: ocene varnosti NHTSA, Wikipedia
  CarPicture.kt  Slika modela: članek prave generacije na Wikipediji in njegova glavna slika
  DecoderText.kt Branje rezultata spletnega dekoderja VIN (EN, PL, DE, SI)
  OcrParser.kt   Pravila za branje prometnega dovoljenja in servisnih nalogov
  Nhtsa.kt       Odpoklici in pritožbe lastnikov (NHTSA), znane težave po km
  SafetyGate.kt  Evropski odpoklici (EU Safety Gate), predpomnilnik in ujemanje
  SafetyLinks.kt Povezave na forume, KBA, TÜV, ADAC
  Reminders.kt   Opomniki in ocena kilometrov
  Obd.kt         ELM327: ukazi, branje odgovorov (CAN in starejši protokoli), kode napak, VIN, opisi kod
  ObdPids.kt     Podatki v živo (mode 01): formule, enote, meje, poraba in turbo
  ObdDiagnosis.kt  Branje celotnega poročila in analiza
  ObdAdapters.kt Seznam podprtih vmesnikov in preizkusni vmesnik
  resources/obd/dtc.tsv.gz  Opisi kod iz OBDex (CC0), zgrajeni s tools/build_dtc.py
  CarAi.kt, LlmBackend.kt  Claude in ChatGPT: dokumenti, VIN, intervali, težave
  I18n.kt        Jeziki: tr() poišče prevod slovenskega besedila v resources/i18n/strings.tsv
  Insurance.kt   Zavarovalna polica: kritja, branje na telefonu, preverjanje kritja po vrsti škode, iskanje
carlog/    Android aplikacija (Jetpack Compose)
  obd/           Povezava z vmesnikom: Bluetooth, Bluetooth LE, Wi-Fi
  ocr/           Prepoznava besedila (ML Kit), PDF
  storage/       JSON datoteka, skenirane strani, nastavitve
  notify/        Dnevni pregled (WorkManager) in obvestila
  ui/            Zasloni in ViewModel
docs/      Spletna stran (prenos, pravilnik o zasebnosti), v docs/en/ angleška, objavljena na GitHub Pages
app/       Trip Scout, druga aplikacija v repozitoriju (glej app/README.md)
```

## Trip Scout

V repozitoriju je še aplikacija **Trip Scout** (načrtovanje potovanj: vreme, varnost, dogodki po dnevih in krajih).
Opis: [app/README.md](app/README.md).
APK: https://github.com/muri26-prog/AutoDiary/releases/download/latest/TripScout.apk
