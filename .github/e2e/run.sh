#!/bin/bash
# Launches the real client with the harness added, then prints the screenshots into the log.
set -u
cd "$(dirname "$0")/../../$1"
cp ../.github/e2e/E2EHarness.java src/main/java/com/strenthphone/
sed -i 's/"com.strenthphone.StrenthphoneClient"/"com.strenthphone.StrenthphoneClient", "com.strenthphone.E2EHarness"/' src/main/resources/fabric.mod.json
mkdir -p run/config
printf 'onboardAccessibility:false\npauseOnLostFocus:false\nrenderDistance:4\nsoundCategory_master:0.0\ntutorialStep:none\n' > run/options.txt
# never talk to a real relay from CI
echo '{"serverUrl":"http://127.0.0.1:9","turnHost":""}' > run/config/strenthphone-server.json
xvfb-run -a -s "-screen 0 1280x720x24" timeout 900 bash gradlew runClient --no-daemon > game.log 2>&1
echo "exit $?"
grep -nE '\[E2E\]|ERROR|Exception|Mixin apply|FATAL|BUILD|^\s+at com\.strenthphone|Caused by' game.log | head -150
if ls run/screenshots/*.png >/dev/null 2>&1; then
  montage -label '%t' -pointsize 18 run/screenshots/*.png -tile 2x -geometry 640x360+4+4 sheet.jpg
  convert sheet.jpg -quality 70 sheet.jpg
  echo "SHEET_BEGIN"; base64 -w 4000 sheet.jpg; echo "SHEET_END"
fi
grep -q '\[E2E\] DONE' game.log
