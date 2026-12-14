CP=$(find ~/.gradle scalable-main/.gradle -name '*.jar' 2>/dev/null | grep -i minecraft | tr '\n' ':')
for c in client.Minecraft client.player.LocalPlayer network.Connection client.KeyboardHandler client.MouseHandler client.multiplayer.MultiPlayerGameMode world.entity.LivingEntity client.player.RemotePlayer world.level.Level client.KeyMapping client.gui.screens.inventory.AbstractContainerScreen; do
  echo "=== net.minecraft.$c"; javap -p -cp "$CP" net.minecraft.$c | grep -v lambda
done
