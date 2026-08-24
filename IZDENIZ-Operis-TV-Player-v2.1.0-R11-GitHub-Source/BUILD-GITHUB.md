# Operis TV Player v2.1.0 R11 - GitHub APK Build

Bu paket Android 11+ icin R11 kaynak paketidir.

## Sabit proje degerleri

- applicationId: `tr.izdeniz.signage`
- minSdk: 30 (Android 11)
- targetSdk / compileSdk: 35
- Java: 17
- Android Gradle Plugin: 8.7.3
- GitHub Gradle: 8.9
- Sunucu ornegi: `http://10.20.128.14:8080`

## GitHub'a yukleme

ZIP'i acin ve ZIP'in icindeki dosya/klasorleri repository kokune yukleyin. Repository kokunde `app`, `.github`, `build.gradle`, `settings.gradle`, `gradle.properties` gorunmelidir. ZIP dosyasini tek dosya olarak yuklemeyin ve bir ust klasor altinda birakmayin.

## Debug APK

GitHub > Actions > `Build R11 Android APK` > Run workflow.

Basarili build sonunda artifact:
`Operis-TV-Player-v2.1.0-R11-debug`

Icerik:
- `app-debug.apk`
- `app-debug.apk.sha256`

## Signed release APK

Repository > Settings > Secrets and variables > Actions icinde su secretlari tanimlayin:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Keystore/private key dosyasini repository'ye yuklemeyin.

Sonra GitHub > Actions > `Build Signed R11 Release APK` > Run workflow.
Workflow imzasiz release olusturmayi reddeder ve `apksigner verify --print-certs` ile APK imzasini build sirasinda kontrol eder.

## Baglanti notu

R11, API trafigini native Android HTTP katmanindan gonderir. Eski calisan APK'daki yerel WebView -> LAN HTTP uyumluluk ayarlari da vendor WebView fallback'i olarak korunmustur. Port otomatik degistirilmez; kaydedilen `8080` adresi kullanilir.
