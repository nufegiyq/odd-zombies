package odd;
import java.util.*;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.util.Identifier;

/** Shows Bedrock players each odd zombie's own body, and lets the plugin tell it what has changed. */
public class OddExtension implements Extension {
    private static final Identifier GONE = Identifier.of("halfgone:zombie"), HEAD = Identifier.of("headinhand:zombie"), DEEP = Identifier.of("sleeper:zombie"), TREE = Identifier.of("rooted:zombie");
    private static final List<String> PLAIN = List.of("torntee", "overalls", "undershirt", "checkedshirt", "bigshirt", "rolledoveralls", "outgrown");
    private final Map<String, CustomEntityDefinition> bodies = new LinkedHashMap<>(Map.of("halfgone", CustomEntityDefinition.of(GONE), "headinhand", CustomEntityDefinition.of(HEAD), "sleeper", CustomEntityDefinition.of(DEEP), "rooted", CustomEntityDefinition.of(TREE)));
    { for (String k : PLAIN) bodies.put(k, CustomEntityDefinition.of(Identifier.of(k + ":zombie"))); }

    @Subscribe public void onDefine(GeyserDefineEntitiesEvent e) { bodies.values().forEach(e::register); logger().info(bodies.size() + " odd zombie bodies registered"); }
    @Subscribe public void onProperties(GeyserDefineEntityPropertiesEvent e) {
        var p = System.getProperties();
        p.put("oddzombies.halfgone.stage", e.registerIntegerProperty(GONE, Identifier.of("halfgone:stage"), 0, 3, 0));
        p.put("oddzombies.halfgone.chase", e.registerBooleanProperty(GONE, Identifier.of("halfgone:chase"), false));
        p.put("oddzombies.headinhand.chase", e.registerBooleanProperty(HEAD, Identifier.of("headinhand:chase"), false));
        p.put("oddzombies.sleeper.state", e.registerIntegerProperty(DEEP, Identifier.of("sleeper:state"), 0, 2, 0));
        p.put("oddzombies.sleeper.chase", e.registerBooleanProperty(DEEP, Identifier.of("sleeper:chase"), false));
        p.put("oddzombies.rooted.state", e.registerIntegerProperty(TREE, Identifier.of("rooted:state"), 0, 2, 0));
        p.put("oddzombies.rooted.chase", e.registerBooleanProperty(TREE, Identifier.of("rooted:chase"), false));
        for (String k : PLAIN) p.put("oddzombies." + k + ".chase", e.registerBooleanProperty(Identifier.of(k + ":zombie"), Identifier.of(k + ":chase"), false));
        logger().info("odd zombie properties registered");
    }
    @Subscribe public void onSpawn(ServerSpawnEntityEvent e) {
        if (System.getProperties().get("oddzombies.ids") instanceof Map<?, ?> ids && ids.get(e.uuid()) instanceof String kind && bodies.get(kind) != null) {
            e.definition(bodies.get(kind));
            e.preSpawnConsumer(z -> z.override(GeyserEntityDataTypes.SCALE, 1f));
        }
    }
}
