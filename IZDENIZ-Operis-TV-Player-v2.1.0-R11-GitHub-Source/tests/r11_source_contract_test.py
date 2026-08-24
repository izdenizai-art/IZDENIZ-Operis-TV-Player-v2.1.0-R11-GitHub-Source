from pathlib import Path
root=Path(__file__).resolve().parents[1]
main=(root/'app/src/main/java/tr/izdeniz/signage/MainActivity.java').read_text()
manifest=(root/'app/src/main/AndroidManifest.xml').read_text()
asset=(root/'app/src/main/assets/index.html').read_text()
required=['OperisApiClient.java','NativeTelemetry.java','ApkInstaller.java','ApkInstallReceiver.java']
for f in required:
    assert (root/'app/src/main/java/tr/izdeniz/signage'/f).exists(), f'missing {f}'
legacy_pin=str(29*50+3)
assert legacy_pin not in main and legacy_pin not in asset, 'maintenance PIN must not be embedded'
assert 'nativeRequest' in asset and 'OperisNative.request' in asset, 'API calls must use native bridge'
for endpoint in ['/api/device/register','/api/device/heartbeat','/api/player/state','/api/device/commands']:
    assert f"fetch(server+'{endpoint}" not in asset, f'WebView fetch still used for {endpoint}'
assert 'PARTIAL_WAKE_LOCK' in main
assert 'applyDeviceOwnerStayAwakePolicy' in main
assert 'ApkInstallReceiver' in manifest
assert 'OperisApiClient' in main
assert 'NativeTelemetry' in main
assert 'cacheMediaNative' in asset
assert 'LAYOUT_APPLY' in asset
assert "BUILD_ID='FINAL-R11'" in asset, 'R11 build identity marker missing'
print('R11 Android source contract PASS')
# Compatibility with the previously working APK: trusted local asset may still reach the configured LAN server
# if the native bridge is unavailable on a vendor WebView. Native HTTP remains the primary path.
assert 'setAllowFileAccessFromFileURLs(true)' in main, 'legacy working WebView compatibility flag missing'
assert 'setAllowUniversalAccessFromFileURLs(true)' in main, 'legacy working WebView universal compatibility flag missing'
assert 'new Thread(() ->' in main and 'showConnectionTest' in main, 'maintenance connection test must not perform network on UI thread'
for p in ['gradle.properties','.github/workflows/build-apk.yml','.github/workflows/build-release-apk.yml']:
    assert (root/p).exists(), f'missing GitHub build file: {p}'
build=(root/'app/build.gradle').read_text()
for marker in ['OPERIS_KEYSTORE_FILE','OPERIS_KEYSTORE_PASSWORD','OPERIS_KEY_ALIAS','OPERIS_KEY_PASSWORD','signingConfigs']:
    assert marker in build, f'missing release signing support: {marker}'
