set -e
mkdir -p build/test
chmod 600 build/test/classes.dex 2>/dev/null || true
javac --release 8 -cp api35.jar -d build/test Test.java Optics.java Sky.java Weather.java Forest.java
d8 --min-api 29 --lib api35.jar --output build/test build/test/local/louis/frost/*.class
chmod 400 build/test/classes.dex
CLASSPATH=$PWD/build/test/classes.dex /system/bin/app_process / local.louis.frost.Test
sha256sum build/*.png
