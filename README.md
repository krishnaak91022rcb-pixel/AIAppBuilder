# मेरा हिसाब (MERA HISAB)

## फाइलें
- app/src/main/java/com/mera/hisab/Data.kt  – Database (Room): Txn टेबल, DAO
- Util.kt  – हिसाब का गणित, PIN, Backup/Restore (AES encrypt), PDF/CSV/Print
- Ui.kt    – ऐप, PIN Lock, Dashboard, लेन-देन लिस्ट/Search/Filter, एंट्री फॉर्म (चीज़-वार खर्च, रसीद फोटो)
- Ui2.kt   – उधार खाते (व्यक्ति-वार), Reports+Charts, Settings, Backup, Recycle Bin
- build.gradle.kts / settings.gradle.kts – Build सेटिंग; .github/workflows/build.yml – GitHub से APK

## APK बनाना
A) Android Studio: Open -> MeraHisab फोल्डर -> Sync -> Build > Build APK(s)
   Release: terminal में `gradle assembleRelease` (या Build > Generate Signed Bundle/APK)
   APK: app/build/outputs/apk/release/app-release.apk
B) सिर्फ फोन से (आसान): GitHub पर नया repo बनाकर यह पूरा फोल्डर upload करें ->
   Actions टैब -> Build APK -> Run -> Artifacts से APK डाउनलोड।
C) Termux (build.sh):
   pkg update -y && pkg install -y openjdk-17 aapt2 curl unzip
   (Android SDK: platforms;android-34 और build-tools;34.0.0 अलग से चाहिए; ANDROID_HOME सेट करें)
   cd MeraHisab && bash build.sh      ->  MeraHisab.apk बनेगी
   नोट: gradle-wrapper.jar इस ZIP में नहीं है; build.sh ज़रूरत पड़ने पर Gradle 8.7 खुद डाउनलोड करती है।

## Permissions
कोई खतरनाक permission नहीं। फोटो/बैकअप फाइल Android के सुरक्षित file picker से।
## Google Drive
Backup सेव करते समय picker में "Drive" चुनें -> सीधे आपके Drive में जाएगा (कोई API key नहीं चाहिए)।
