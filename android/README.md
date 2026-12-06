# Vandaag – homescreen-widget

Eén transparante Android-widget (4×4, schaalbaar) die op je wallpaper zweeft:

| Onderdeel | Hoe |
|---|---|
| Klok + datum | Native `TextClock` met schaduw, altijd live. Tik = wekkers |
| Weer | [Open-Meteo](https://open-meteo.com) (geen key), plaats instelbaar. Tik = alles verversen |
| Spotify | Officiële Web API (OAuth PKCE): play/pause, vorige/volgende, bij podcasts −15/+15 s. Kaart krijgt een vervaagde hoes als achtergrond en een accentkleur uit de hoes |
| WhatsApp | Laatste 3 gesprekken met profielfoto, afzender en bericht. Tik = dat gesprek openen |

WhatsApp heeft geen API voor persoonlijke chats; de widget leest daarom de WhatsApp-meldingen
via Android's meldingstoegang (zoals een smartwatch). Dezelfde toegang geeft live Spotify-updates.

Gebouwd met Kotlin + Jetpack Glance, minSdk 31 (Android 12).

## Installeren

1. Push naar `main` bouwt de APK en zet hem op Releases → **widget-latest** (`vandaag.apk`).
   Op andere branches staat hij als artifact bij de Actions-run.
2. Open de APK op je telefoon en sta "installeren uit onbekende bron" toe.
3. Open de app **Vandaag** en stel in:
   - **Spotify**: maak een app op <https://developer.spotify.com/dashboard> (Web API),
     redirect URI `vandaag://spotify-callback`, plak de Client ID, tik op Koppelen.
     Besturen vereist Spotify Premium.
   - **WhatsApp**: geef meldingstoegang. Optioneel: berichttekst verbergen.
   - **Weer**: plaatsnaam.
4. Houd je homescreen ingedrukt → Widgets → Vandaag.

## Lokaal bouwen

```bash
cd android
./gradlew assembleDebug   # → app/build/outputs/apk/debug/app-debug.apk
```

`app/sideload.keystore` is een vaste ondertekensleutel (wachtwoord `vandaag`), zodat elke
nieuwe build als update over de vorige installeert. Alleen voor sideloaden, niet voor de Play Store.
