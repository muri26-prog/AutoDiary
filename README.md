# AutoDiary (Android)

**English** · [Slovenščina](README.sl.md)

A car maintenance log. Add a vehicle by its VIN, with a photo of the registration certificate, or by hand.
Photograph service orders and invoices, and the app builds the history from them (what was replaced, when and at what mileage),
reminds you of the next service, tyres, registration and insurance, and finds recalls and known issues for your model.
Scan your insurance policy, and after an accident or damage check whether it covers you.
With an OBD adapter (ELM327, Carly, Vgate, OBDLink ...) it reads trouble codes, readiness for the roadworthiness test and live engine data.

Most features are **free and need no API key**. A Claude or ChatGPT key is optional and improves document reading.

The app is available in English, German, Spanish and Slovenian (Settings → Language; by default the phone's language). Colours: green (light or dark like the phone), white or grey (Settings → Colours).

## Screenshots

<table>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/vehicles-dark.webp"><img src="docs/screenshots/vehicles.webp" width="240" alt="My vehicles"></picture><br><sub>My vehicles</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/reminders-dark.webp"><img src="docs/screenshots/reminders.webp" width="240" alt="Status: service, insurance, mileage"></picture><br><sub>Status: service, insurance, mileage</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/history-dark.webp"><img src="docs/screenshots/history.webp" width="240" alt="Service history"></picture><br><sub>Service history</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/issues-dark.webp"><img src="docs/screenshots/issues.webp" width="240" alt="Recalls and known issues"></picture><br><sub>Recalls and known issues</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/data-dark.webp"><img src="docs/screenshots/data.webp" width="240" alt="Vehicle data"></picture><br><sub>Vehicle data</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/new-vehicle-dark.webp"><img src="docs/screenshots/new-vehicle.webp" width="240" alt="New vehicle: VIN or photo"></picture><br><sub>New vehicle: VIN or photo</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-overview-dark.webp"><img src="docs/screenshots/obd-overview.webp" width="240" alt="OBD diagnostics: trouble codes"></picture><br><sub>OBD diagnostics: trouble codes</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-live-dark.webp"><img src="docs/screenshots/obd-live.webp" width="240" alt="OBD live"></picture><br><sub>OBD live</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/obd-history-dark.webp"><img src="docs/screenshots/obd-history.webp" width="240" alt="OBD reading history"></picture><br><sub>OBD reading history</sub></td>
</tr>
<tr>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/insurance-dark.webp"><img src="docs/screenshots/insurance.webp" width="240" alt="Insurance policy"></picture><br><sub>Insurance policy</sub></td>
<td align="center" width="33%"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/insurance-check-dark.webp"><img src="docs/screenshots/insurance-check.webp" width="240" alt="Am I covered?"></picture><br><sub>Am I covered?</sub></td>
<td></td>
</tr>
</table>

The screenshots use sample data. On a phone in dark mode the dark screenshots are shown.

## Installation

Website with a download button: **https://muri26-prog.github.io/AutoDiary/en/**

Direct link to the APK: https://github.com/muri26-prog/AutoDiary/releases/download/latest/AvtoDnevnik.apk

Open the downloaded file and allow *Install unknown apps* for the browser. Android 8.0 or newer is required.
The APK is signed with a permanent key, so a new version installs over the old one and your data stays.
All releases: https://github.com/muri26-prog/AutoDiary/releases/tag/latest

## Features

### Vehicle and VIN

| Feature | Source | Key |
|---|---|---|
| VIN check: manufacturer, country, model year, check digit, meaning of every character | On the phone | No |
| Model and generation from the VIN for VW, Audi, Škoda, Seat and Mercedes-Benz (e.g. "Golf VII (5G)", "C-Class (204)") | On the phone | No |
| **Get data from the VIN** button: model, engine, gearbox, safety equipment, plant, safety ratings (stars), generation description and picture | NHTSA vPIC, NHTSA safety ratings, Wikipedia | No |
| Vehicle picture: automatic as soon as make and model are entered, the right generation for the model year (e.g. Golf Mk7, Octavia 5E) | Wikipedia | No |
| **Online decoders** (vindecoder.pl, VINDecoderz, carVertical, Vincario): the page opens in the app, the VIN is entered for you and the result is taken over. Fallback: copy and **Paste result** | Built-in browser | No |
| Reading the registration certificate or VIN plate from a photo: VIN, make, model, dates, engine code (P.5), power, displacement, fuel, emission class (V.9), CO2, weights, type approval (K), colour, seats | Text recognition on the phone (ML Kit) | No |
| More accurate document reading and data the free sources lack (oil, tyres, gearbox code ...) | Claude or ChatGPT with web search | Yes |

### Service history

| Feature | Source | Key |
|---|---|---|
| Scanning a service order, invoice, tyre shop receipt or roadworthiness test report (photo or PDF, several pages): date, mileage, document number, total, **every line** with quantity and amount (also unknown parts, consumables and handwritten labour), warning when the lines do not add up | On the phone (ML Kit) | No |
| Document scanner: finds the page edges, straightens the page and removes shadows before reading (falls back to the camera app) | Google Play services, on the phone | No |
| Accurate reading: individual work items, prices, workshop recommendations | Claude or ChatGPT | Yes |
| History per vehicle, filter by type of work, costs, saved document images | On the phone | No |

### Reminders

| Feature | Source | Key |
|---|---|---|
| Intervals by km and time (oil, filters, timing belt, brake fluid ...), next service from the service order, workshop recommendations | On the phone, daily notification | No |
| Registration, insurance, seasonal tyre change (winter equipment in Slovenia from 15 November to 15 March) | On the phone | No |
| Warning about a new recall and when the vehicle reaches the mileage at which a known issue often appears | On the phone | No |
| Manufacturer's intervals for the exact model and engine | Claude or ChatGPT with web search | Yes |
| Add a reminder to the calendar | Phone calendar | No |
| Each reminder: **History** of earlier entries for that work (tap to open the record) and **Add entry** with the work filled in | On the phone | No |

### Recalls and known issues (*Issues* tab)

| Feature | Source | Key |
|---|---|---|
| **European recalls**: matched by type-approval number (field K) or by make, model and production period; hazard, remedy, vehicles affected, link to the manufacturer | EU Safety Gate (European Commission) | No |
| US recalls | NHTSA (US) | No |
| **Known issues by mileage**: owner complaints grouped by fault, with the usual km range and sample reports | NHTSA (US) | No |
| Links to forums (Slovenian, motor-talk, Reddit), TÜV, ADAC, KBA | Browser | No |
| Summary of forums and European sources | Claude or ChatGPT with web search | Yes |

### OBD diagnostics (adapter in the OBD socket)

| Feature | Source | Key |
|---|---|---|
| Connection to **ELM327** adapters over Bluetooth, Bluetooth LE and Wi-Fi; model choice in Settings: Carly, Vgate iCar Pro / vLinker, OBDLink, Veepeak, Konnwei, Carista, generic ELM327 | Adapter | No |
| **Trouble codes** (stored, pending, permanent) with description, common causes and a rough repair cost, freeze frame | Adapter, OBDex collection (9,533 codes, in English) | No |
| **Readiness for the roadworthiness test** (self-diagnostic monitors), engine light, km and time since codes were cleared | Adapter | No |
| **Control unit fault memory** (UDS) of the engine and gearbox on CAN cars: maker codes and faults that are not active now, each with its status (active, stored, pending, history) | Adapter | No |
| **Component self-tests** (mode 06): results with their limits, failed tests and values close to a limit (catalyst, oxygen sensors, EGR, turbo, DPF ...), misfires per cylinder; how often the self-tests finish (IUPR) | Adapter | No |
| **Analysis**: battery and charging, overheating or thermostat, fuel mixture, particulate filter, recently cleared codes (when buying a used car), mileage and VIN mismatch, codes linked to the model's known issues | On the phone | No |
| **Live dashboard**: RPM, speed, temperatures, consumption, turbo, battery, fuel trims, lambda, catalyst, DPF … (as far as the car reports them), with min and max | Adapter | No |
| Control unit software (CAL ID, CVN), OBD standard, fuel; reading history: recurring codes, earlier codes that are gone, codes cleared between readings, falling battery voltage | Adapter | No |
| Test without an adapter (made-up data) | On the phone | No |

### Insurance policy

| Feature | Source | Key |
|---|---|---|
| Scanning the policy and terms (photos or the PDF from the insurer): insurer, policy number, period, premium, bonus, plate, VIN, claims and assistance phone numbers, covers with excess | On the phone (ML Kit) | No |
| **Am I covered?**: choose what happened (own fault, other driver at fault, unknown culprit or car park, vandalism, hail and storm, glass, theft, fire, wildlife, marten, injuries, breakdown, tyres) and see which cover pays, the excess and the passages in the terms | On the phone | No |
| Search the policy and terms (accents and word endings do not matter) | On the phone | No |
| Call buttons for assistance and claims, steps after an accident (European accident statement) | On the phone | No |
| Slovenian insurers recognised by name, former name and brand: Triglav, Sava, Generali (also Adriatic Slovenica), WIZ (Generali), GRAWE, Groupama, Allianz, Wiener Städtische, Merkur; product names such as AO plus, Kasko elite or Flexi kasko | On the phone | No |
| **Ask an AI in the browser**: the app writes the question with insurer, product, period, premium, covers, excess, the damage and passages from the terms (without names, policy number, plate or VIN), you check it, and it opens in ChatGPT or Claude or goes to another app | ChatGPT or Claude website | No |
| Exclusions and obligations from the terms; a free-text question ("a branch fell on the bonnet while parked") answered from your policy with the deciding clause and what to do now | Claude or ChatGPT | Yes |

### Other

- Backup: JSON export and import (Settings).
- Choice of AI: Claude (Anthropic) or ChatGPT (OpenAI), with your own key and model.
- Language: English, Deutsch, Español, Slovenščina or the phone's language. Translations are in `carcore/src/main/resources/i18n/strings.tsv`.

## Usage

1. **Add vehicle**:
   - enter the VIN and tap **Get data from the VIN**, or
   - photograph the registration certificate or VIN plate and tap **Read data on the phone (free)**.

   For more data tap **Online decoders**. Check the fields and tap **Save vehicle**.
   Later you can scan the registration certificate again in the **Data** tab: the data read opens in the editor and the pages are kept with the vehicle.
2. **New entry → Scan service order / invoice**: photograph all pages or choose a PDF, then tap
   **Read on the phone (free)** or **Read with Claude/ChatGPT**. Check the data and tap **Save to history**.
3. The **Status** tab shows what is overdue or due soon. From the records the app estimates the yearly mileage
   and predicts when a km interval will be reached. Enter the odometer reading by hand now and then.
   For cars older than 8 years there is no "regular service" reminder; oil, filters, belts and the other jobs keep theirs.
   The tab is split into Kilometres, Service and maintenance, Insurance and registration, and Recalls and known issues; tap a section to open it.
   **Hide** removes a reminder you do not need; it is listed under **Hidden items**, where **Show again** brings it back.
4. **Issues → Check for free** finds recalls and known issues. Tap a card for details.
   The first check downloads the European database (about 5 MB, up to 1 minute); later checks fetch only new weeks.
5. The **Data** tab shows all collected vehicle data by source. **Service intervals** can be changed by hand
   or researched with AI. Intervals set by hand always take precedence.
6. **Insurance**: on the vehicle tap the **Insurance** card, then **Scan policy**. Photograph the policy page with the covers
   and, if you have them, the terms, or choose the PDF. Check the covers and the excess and tap **Save policy**.
   After an accident open the card again: **Am I covered?** shows which cover pays, and the buttons call assistance or report the claim.
   The check is for information only; the insurer decides.
7. **OBD diagnostics** (the **Diagnostics** tab of the vehicle):
   - In **Settings → OBD adapter** choose the adapter model, then **Choose** and the Bluetooth device (or enter the Wi-Fi address).
     Pair classic Bluetooth adapters in the phone's settings first; the app finds Bluetooth LE adapters itself.
   - Plug the adapter into the OBD socket (usually under the steering wheel) and switch on the ignition.
   - On the vehicle tap the chip icon or the **OBD diagnostics** card, then **Connect**. Reading takes 10 to 30 seconds,
     the reading is saved to the history, and the vehicle's mileage and VIN are filled in.
   - The **Live** tab shows engine data while it is open. Without an adapter choose **Test without an adapter**.

## How reminders are calculated

- For each type of work the latest record and the interval are taken (km or months, whichever comes first).
  Status: *Overdue*, *Soon* (by default 30 days or 1,500 km), *Check*, *OK*, *No data*.
- If the work is not in the history but the vehicle is already past the interval (by km or age), the status is *Check*.
- Tyres: the reminder for winter tyres starts on 15 October, for summer tyres on 15 March. Turn it off on the vehicle for all-season tyres.

## Privacy and costs

Privacy policy: https://muri26-prog.github.io/AutoDiary/en/privacy.html

- All data and scanned pages stay on the phone, in the app's private storage.
- The free sources (NHTSA, EU Safety Gate, Wikipedia, online decoders) receive only the VIN, or the make, model and year.
- Document images are sent to the AI provider (Anthropic or OpenAI) only when you tap the AI reading button.
  For an insurance policy also when you ask whether a damage is covered: then the policy pages and your description are sent.
- AI costs go to your account with the provider. Use a separate key and set a spending limit.
- The API key is stored only on the phone and is not part of the APK.
- Data from the OBD adapter goes straight to the phone (over Bluetooth or the adapter's Wi-Fi) and is not sent anywhere.

## Limitations

- **Always check the data that was read** before saving: text recognition and AI can make mistakes with a poor picture.
- **Whether a recall applies to your vehicle is confirmed by an authorised workshop from the VIN.** Matching by model name can be
  too broad when a campaign does not state a production period. It is more precise with field K (type approval) filled in.
- **Owner complaints (NHTSA) are for the US market.** Models not sold there (Škoda, Renault, Peugeot,
  Opel, Dacia ...) have no complaints. Mileage is read from the owners' text, so ranges are approximate.
- Descriptions of recalls and complaints are in English, as in the source databases.
- The engine code, emission class and weights of European vehicles are not encoded in the VIN: read them from the registration certificate.
- For Ford (Europe) the VIN does not reveal the model; for some makes the model year from the VIN is only an estimate.
- Online decoders have no public API. If a page changes its form, enter the VIN yourself (it is already copied).
  Check each site's terms of use.
- The general default intervals are not manufacturer data.
- **OBD reads mainly standard data (SAE J1979)**: engine and emission codes, self-tests and live data; on CAN cars
  also the engine and gearbox fault memory (UDS), whose maker codes have no description. ABS, airbags,
  service interval and coding are not part of the standard; paid apps with
  factory databases offer that (e.g. Carly). The app does not clear codes and changes nothing in the car.
- **Carly** officially supports only its own app. It works only if the adapter answers like an ELM327; the first connection attempt shows this.
- The odometer over OBD is reported mainly by vehicles from 2019 on.
- The JSON export does not include scanned images.
- German and Spanish translations were made without a native-speaker review; corrections are welcome.

## Development

You need the Android SDK (API 36) and JDK 17.

```bash
./gradlew :carcore:test :carlog:assembleDebug
# APK: carlog/build/outputs/apk/debug/carlog-debug.apk
```

Every push to GitHub runs CI (`.github/workflows/android.yml`): tests, build and publishing the APK to the `latest` release.
The signing key is in `signing/`, the password in the GitHub secret `SIGNING_PASSWORD`.

### Translations

Texts in the code are written in Slovenian and wrapped in `tr("...")`; the Slovenian text is the key.
`carcore/src/main/resources/i18n/strings.tsv` holds one row per text: `sl`, `en`, `de`, `es`, separated by tabs.
`{0}`, `{1}` are values; plurals list the forms separated by `|` (four in Slovenian, two in the other languages).
`I18nTest` fails if a text has no translation or its placeholders differ.

```
carcore/   Plain Kotlin/JVM, tests without Android
  Model.kt       Vehicle, record, work items, categories, default intervals
  Vin.kt         Offline VIN decoding, model codes for VW/Audi/Škoda/Seat/Mercedes
  Vpic.kt        Online VIN database (NHTSA vPIC)
  VehicleData.kt Collecting data from the VIN: NHTSA safety ratings, Wikipedia
  CarPicture.kt  Model picture: the right generation's Wikipedia article and its main image
  DecoderText.kt Reading the result of an online VIN decoder (EN, PL, DE, SI)
  OcrParser.kt   Rules for reading registration certificates and service orders
  Nhtsa.kt       Recalls and owner complaints (NHTSA), known issues by mileage
  SafetyGate.kt  European recalls (EU Safety Gate), cache and matching
  SafetyLinks.kt Links to forums, KBA, TÜV, ADAC
  Reminders.kt   Reminders, sections of the Status tab, mileage estimate
  Obd.kt         ELM327: commands, parsing replies (CAN and older protocols), trouble codes, VIN, code descriptions
  ObdPids.kt     Live data (mode 01): formulas, units, limits, consumption and turbo
  ObdDiagnosis.kt  Reading the full report and the analysis
  ObdAdapters.kt List of supported adapters and the demo adapter
  I18n.kt        Languages: tr() looks up the translation of a Slovenian text in resources/i18n/strings.tsv
  Insurance.kt   Insurance policy: covers, reading on the phone, coverage check by damage type, search
  resources/obd/dtc.tsv.gz  Code descriptions from OBDex (CC0), built with tools/build_dtc.py
  CarAi.kt, LlmBackend.kt  Claude and ChatGPT: documents, VIN, intervals, issues
carlog/    Android app (Jetpack Compose)
  obd/           Adapter connection: Bluetooth, Bluetooth LE, Wi-Fi
  ocr/           Text recognition (ML Kit), PDF
  storage/       JSON file, scanned pages, settings
  notify/        Daily check (WorkManager) and notifications
  ui/            Screens and ViewModel
docs/      Website (download, privacy policy) in Slovenian, docs/en/ in English, published on GitHub Pages
app/       Trip Scout, another app in the repository (see app/README.md)
```

## Trip Scout

The repository also contains **Trip Scout** (trip planning: weather, safety, events by day and place).
Description: [app/README.md](app/README.md).
APK: https://github.com/muri26-prog/AutoDiary/releases/download/latest/TripScout.apk
