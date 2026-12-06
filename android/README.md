# Vandaag – homescreen-widget

Eén Android-widget (4×4, schaalbaar) die klok, weer, Spotify en je 75 Medium-dag combineert.

| Onderdeel | Hoe |
|---|---|
| Klok + datum | Native `TextClock`, altijd live, kost niets |
| Weer | [Open-Meteo](https://open-meteo.com) (geen key), plaats instelbaar. Tik = alles verversen |
| Spotify | Officiële Web API (OAuth PKCE): play/pause, vorige/volgende, bij podcasts −15/+15 s. Tik op hoes = Spotify openen |
| 75 Medium | Zelfde API als de webapp: dag X/Y, 6 taken aftikken, +1 glas water. Tik op "DAG" = webapp openen |

Gebouwd met Kotlin + Jetpack Glance, minSdk 31 (Android 12).

## Installeren

1. Push naar `main` bouwt de APK en zet hem op Releases → **widget-latest** (`vandaag.apk`).
   Op andere branches staat hij als artifact bij de Actions-run.
2. Open de APK op je telefoon en sta "installeren uit onbekende bron" toe.
3. Open de app **Vandaag** en stel in:
   - **75 Medium**: adres van de Static Web App + je naam.
   - **Spotify**: maak een app op <https://developer.spotify.com/dashboard> (Web API),
     redirect URI `vandaag://spotify-callback`, plak de Client ID, tik op Koppelen.
     Besturen vereist Spotify Premium.
   - **Live updates** (optioneel): geef meldingstoegang, dan ziet de widget meteen
     wanneer Spotify van nummer wisselt. Zonder: verversen na elke tik en elke 15 min.
   - **Weer**: plaatsnaam.
4. Houd je homescreen ingedrukt → Widgets → Vandaag.

## Lokaal bouwen

```bash
cd android
./gradlew assembleDebug   # → app/build/outputs/apk/debug/app-debug.apk
```

`app/sideload.keystore` is een vaste ondertekensleutel (wachtwoord `vandaag`), zodat elke
nieuwe build als update over de vorige installeert. Hij is alleen voor sideloaden, niet voor de Play Store.
