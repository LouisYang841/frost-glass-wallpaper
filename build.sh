set -eu
mkdir -p build/classes
aapt package -f -M AndroidManifest.xml -S res -A assets -I api35.jar -F build/base.apk
javac --release 8 -cp api35.jar -d build/classes Optics.java Sky.java Weather.java Mist.java Forest.java Preview.java Settings.java
d8 --min-api 29 --lib api35.jar --output build build/classes/local/louis/frost/*.class
(cd build && aapt add base.apk classes.dex)
zipalign -f 4 build/base.apk build/aligned.apk
if [ ! -f local.jks ];then
 keytool -genkeypair -alias frost -keystore local.jks -storepass changeit -keypass changeit -keyalg RSA -validity 10000 -dname CN=Frost
fi
apksigner sign --ks local.jks --ks-pass pass:changeit --out Frost.apk build/aligned.apk
apksigner verify Frost.apk
