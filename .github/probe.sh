# Debug helper for porting: each line of .github/probe.txt is a simple class name.
[ -s .github/probe.txt ] || exit 0
CP=$(find ~/.gradle scalable-main/.gradle -name '*.jar' 2>/dev/null | grep -iE 'minecraft' | tr '\n' ':')
echo "$CP" | tr ':' '\n' > /tmp/jars
: > /tmp/classes
for j in $(cat /tmp/jars); do unzip -Z1 "$j" 2>/dev/null | grep -E '^(net/minecraft|com/mojang)/.*\.class$' >> /tmp/classes; done
sort -u /tmp/classes -o /tmp/classes
while read -r name; do
  [ -n "$name" ] || continue
  for c in $(grep -E "/${name}\.class$" /tmp/classes | sed 's/\.class$//; s#/#.#g'); do
    echo "=== $c"
    javap -p -cp "$CP" "$c" | grep -v lambda
  done
  grep -qE "/${name}\.class$" /tmp/classes || { echo "=== MISSING $name"; grep -i "${name}[^/]*\.class$" /tmp/classes | head -15; }
done < .github/probe.txt
