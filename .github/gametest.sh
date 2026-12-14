# CI only: add the smoke test to a throwaway copy of the sources and run the client.
set -e
cp -r .github/gametest/dev/. scalable-main/src/main/java/dev/
cd scalable-main
sed -i 's/"main": \[/"fabric-client-gametest": ["dev.lvstrng.scalable.citest.SmokeTest"],\n    "main": [/' src/main/resources/fabric.mod.json
cat >> build.gradle <<'G'
loom { runs { client { vmArg "-Dfabric.client.gametest" } } }
G
timeout 600 xvfb-run -a ./gradlew runClient
