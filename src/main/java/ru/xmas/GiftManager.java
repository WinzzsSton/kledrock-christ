package ru.xmas;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class GiftManager implements Listener {

    private static final String TAG_GIFT = "xmas_gift";     // хитбокс
    private static final String TAG_PART = "xmas_part_";    // + индекс детали
    private static final String TAG_GROUP = "xmas_g_";      // + id подарка
    private static final String TAG_RARITY = "xmas_r_";     // + id редкости
    private static final int PACK = 99;                     // деталь из ресурспака
    private static final float SIZE = 1.25f;                // общий размер модели
    private static final MiniMessage MM = MiniMessage.miniMessage();

    // ------------------------------------------------------------------ модель

    /** kind: 0 = корпус, 1 = лента, 2 = драгоценность. top = часть крышки (улетает при открытии). */
    private record Part(float ox, float oy, float oz, float sx, float sy, float sz,
                        Quaternionf rot, int kind, boolean top) {}

    /** Поза всей модели: поворот, смещение, масштаб, подъём крышки. */
    private record Pose(float spin, float dx, float dy, float dz, float k, float lift) {}

    private static Part part(float ox, float oy, float oz, float sx, float sy, float sz,
                             Quaternionf rot, int kind, boolean top) {
        return new Part(ox * SIZE, oy * SIZE, oz * SIZE, sx * SIZE, sy * SIZE, sz * SIZE, rot, kind, top);
    }

    private static final Part[] PARTS = buildParts();

    private static Part[] buildParts() {
        float tilt = (float) Math.toRadians(35);
        float quarter = (float) (Math.PI / 2);
        float diamond = (float) Math.toRadians(45);
        List<Part> l = new ArrayList<>();
        l.add(part(0, .46f, 0, .80f, .62f, .80f, new Quaternionf(), 0, false));   // 0 корпус
        l.add(part(0, .46f, 0, .84f, .66f, .16f, new Quaternionf(), 1, false));   // 1 лента корпуса
        l.add(part(0, .46f, 0, .16f, .66f, .84f, new Quaternionf(), 1, false));   // 2
        l.add(part(0, .86f, 0, .92f, .18f, .92f, new Quaternionf(), 0, true));    // 3 крышка
        l.add(part(0, .86f, 0, .96f, .20f, .17f, new Quaternionf(), 1, true));    // 4 лента крышки
        l.add(part(0, .86f, 0, .17f, .20f, .96f, new Quaternionf(), 1, true));    // 5
        l.add(part(0, 1.02f, 0, .18f, .16f, .18f, new Quaternionf(), 1, true));   // 6 узел
        l.add(part(-.17f, 1.07f, 0, .40f, .11f, .11f, new Quaternionf().rotateZ(-tilt), 1, true));  // 7 бант
        l.add(part(.17f, 1.07f, 0, .40f, .11f, .11f, new Quaternionf().rotateZ(tilt), 1, true));    // 8
        l.add(part(0, 1.07f, .17f, .40f, .11f, .11f, new Quaternionf().rotateY(quarter).rotateZ(-tilt), 1, true)); // 9
        l.add(part(0, 1.07f, -.17f, .40f, .11f, .11f, new Quaternionf().rotateY(quarter).rotateZ(tilt), 1, true)); // 10
        l.add(part(0, 1.19f, 0, .16f, .16f, .16f, new Quaternionf().rotateX(diamond).rotateZ(diamond), 2, true));  // 11 камень
        return l.toArray(new Part[0]);
    }

    // палитры по редкости: [редкость][варианты]
    private static final Material[][] BOX = {
            {Material.RED_WOOL, Material.GREEN_WOOL, Material.BLUE_WOOL},
            {Material.LAPIS_BLOCK, Material.REDSTONE_BLOCK},
            {Material.AMETHYST_BLOCK, Material.PURPUR_BLOCK},
            {Material.NETHERITE_BLOCK}};
    private static final Material[] RIBBON = {
            Material.WHITE_CONCRETE, Material.GOLD_BLOCK, Material.DIAMOND_BLOCK, Material.GOLD_BLOCK};
    private static final Material[] ACCENT = {
            Material.GOLD_BLOCK, Material.DIAMOND_BLOCK, Material.EMERALD_BLOCK, Material.DIAMOND_BLOCK};

    private static Transformation transform(Part p, Pose o) {
        Quaternionf spinQ = new Quaternionf().rotateY(o.spin());
        Quaternionf l = new Quaternionf(spinQ).mul(p.rot());
        Vector3f s = new Vector3f(p.sx() * o.k(), p.sy() * o.k(), p.sz() * o.k());
        Vector3f center = new Vector3f(s).mul(0.5f).rotate(l);
        Vector3f off = new Vector3f(p.ox() * o.k(), p.oy() * o.k() + o.dy() + (p.top() ? o.lift() : 0f), p.oz() * o.k())
                .rotate(spinQ);
        off.add(o.dx(), 0f, o.dz());
        return new Transformation(off.sub(center), l, s, new Quaternionf());
    }

    private Transformation packTransform(Pose o) {
        float s = (float) plugin.getConfig().getDouble("gifts.item-model-scale", 1.4) * o.k();
        return new Transformation(new Vector3f(o.dx(), 0.6f * SIZE * o.k() + o.dy() + o.lift(), o.dz()),
                new Quaternionf().rotateY(o.spin()), new Vector3f(s, s, s), new Quaternionf());
    }

    private Transformation partTransform(int idx, Pose o) {
        return idx == PACK ? packTransform(o) : transform(PARTS[idx], o);
    }

    // ------------------------------------------------------------------ данные

    private static final class Rarity {
        final String id, name, c1, c2, itemModel;
        final int ordinal, weight, amin, amax, lmin, lmax;
        final boolean rest;
        final Color color;
        final List<Material> mats = new ArrayList<>();

        Rarity(String id, int ordinal, ConfigurationSection s) {
            this.id = id;
            this.ordinal = ordinal;
            this.name = s.getString("name", id);
            this.weight = Math.max(0, s.getInt("weight", 1));
            this.c1 = s.getString("color1", "#ffd700");
            this.c2 = s.getString("color2", "#ffffff");
            this.itemModel = s.getString("item-model", "");
            this.amin = Math.max(1, s.getInt("amount-min", 1));
            this.amax = Math.max(this.amin, s.getInt("amount-max", 16));
            this.lmin = Math.max(0, s.getInt("levels-min", 3));
            this.lmax = Math.max(this.lmin, s.getInt("levels-max", 10));
            this.rest = s.getBoolean("rest", false);
            Color col;
            try { col = Color.fromRGB(Integer.parseInt(c1.replace("#", ""), 16) & 0xFFFFFF); }
            catch (NumberFormatException ex) { col = Color.fromRGB(0xFFD700); }
            this.color = col;
        }
    }

    private static final class Model {
        final String group;
        final Location loc;
        final Rarity rarity;
        final List<Display> displays = new ArrayList<>();
        final List<Integer> idx = new ArrayList<>();
        final float phase;
        final int phaseInt;
        boolean opening;

        Model(String group, Location loc, Rarity rarity) {
            this.group = group;
            this.loc = loc;
            this.rarity = rarity;
            this.phase = Math.floorMod(group.hashCode(), 628) / 100f;
            this.phaseInt = Math.floorMod(group.hashCode(), 18);
        }
    }

    private record Ref(Location loc, String rarity) {}

    private final XmasPlugin plugin;
    private final List<Rarity> rarities = new ArrayList<>();
    private final List<Ref> gifts = new ArrayList<>();
    private final Map<String, Model> models = new HashMap<>();
    private final Set<UUID> opening = new HashSet<>();
    private final File dataFile;
    private int step = 0;

    public GiftManager(XmasPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
    }

    // ------------------------------------------------------------------ запуск

    public void start() {
        buildLoot();
        load();
        if (!plugin.getConfig().getBoolean("gifts.enabled", true)) return;
        Bukkit.getPluginManager().registerEvents(this, plugin);

        long interval = Math.max(1, plugin.getConfig().getLong("gifts.interval-minutes", 30)) * 60L * 20L;
        Bukkit.getScheduler().runTaskTimer(plugin, this::spawnWave, interval, interval);
        Bukkit.getScheduler().runTaskTimer(plugin, this::animate, 40L, 5L);

        // подцепить подарки, которые уже стоят в загруженных чанках
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (World w : Bukkit.getWorlds()) register(w.getEntities());
        });
    }

    /** Пул блоков по редкостям; админские блоки исключены. */
    public void buildLoot() {
        rarities.clear();
        Set<String> black = new HashSet<>(Set.of(
                "COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "REPEATING_COMMAND_BLOCK",
                "STRUCTURE_BLOCK", "STRUCTURE_VOID", "JIGSAW", "BARRIER", "LIGHT", "BEDROCK",
                "SPAWNER", "TRIAL_SPAWNER", "VAULT", "REINFORCED_DEEPSLATE",
                "END_PORTAL_FRAME", "END_PORTAL", "END_GATEWAY", "NETHER_PORTAL",
                "TEST_BLOCK", "TEST_INSTANCE_BLOCK", "PETRIFIED_OAK_SLAB", "BUDDING_AMETHYST",
                "FROSTED_ICE", "MOVING_PISTON", "PISTON_HEAD", "CHORUS_PLANT"));
        for (String s : plugin.getConfig().getStringList("gifts.extra-blacklist")) black.add(s.toUpperCase(Locale.ROOT));

        Set<Material> pool = new LinkedHashSet<>();
        for (Material m : Material.values()) {
            if (m.isLegacy() || m.isAir() || !m.isBlock() || !m.isItem()) continue;
            if (black.contains(m.name()) || m.name().startsWith("INFESTED_")) continue;
            pool.add(m);
        }

        ConfigurationSection root = plugin.getConfig().getConfigurationSection("rarities");
        if (root == null) {
            MemoryConfiguration mem = new MemoryConfiguration();
            mem.set("common.rest", true);
            root = mem;
        }

        Set<Material> assigned = new HashSet<>();
        Rarity restRarity = null;
        int ord = 0;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Rarity r = new Rarity(id, ord++, s);
            for (String n : s.getStringList("blocks")) {
                Material m = Material.matchMaterial(n);
                if (m == null || !pool.contains(m)) {
                    plugin.getLogger().warning("Редкость " + id + ": блок '" + n + "' не найден или запрещён.");
                    continue;
                }
                r.mats.add(m);
                assigned.add(m);
            }
            if (r.rest) restRarity = r;
            rarities.add(r);
        }
        if (restRarity != null) {
            for (Material m : pool) if (!assigned.contains(m)) restRarity.mats.add(m);
        }
        for (Rarity r : rarities) plugin.getLogger().info("Редкость " + r.id + ": блоков " + r.mats.size());
    }

    private Rarity pickRarity() {
        int total = 0;
        for (Rarity r : rarities) total += r.weight;
        if (total <= 0) return rarities.get(0);
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (Rarity r : rarities) {
            roll -= r.weight;
            if (roll < 0) return r;
        }
        return rarities.get(0);
    }

    private Rarity findRarity(String id) {
        for (Rarity r : rarities) if (r.id.equalsIgnoreCase(id)) return r;
        return null;
    }

    // ------------------------------------------------------------------ спавн волны

    public void spawnWave() {
        World w = plugin.world();
        if (w == null || rarities.isEmpty()) {
            plugin.getLogger().warning("Мир не найден или нет редкостей, проверьте config.yml.");
            return;
        }
        int n = plugin.getConfig().getInt("gifts.per-wave", 15);
        if (plugin.getConfig().getBoolean("gifts.announce", true)) announceWave(n);
        for (int i = 0; i < n; i++) tryPlace(w, 10, pickRarity());
    }

    private void tryPlace(World w, int attempts, Rarity rarity) {
        if (attempts <= 0) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int half = plugin.getConfig().getInt("gifts.half-size", 25000);
        int x = plugin.getConfig().getInt("gifts.center-x", 0) + r.nextInt(-half, half + 1);
        int z = plugin.getConfig().getInt("gifts.center-z", 0) + r.nextInt(-half, half + 1);

        w.getChunkAtAsync(x >> 4, z >> 4, true).thenAccept(chunk ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Block top = w.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    Material t = top.getType();
                    if (top.isLiquid() || t == Material.ICE || t == Material.PACKED_ICE || t == Material.BLUE_ICE) {
                        tryPlace(w, attempts - 1, rarity); // океан/лёд - пробуем другое место
                        return;
                    }
                    Location base = top.getLocation().add(0.5, 1, 0.5);
                    spawnGift(base, rarity);
                    gifts.add(new Ref(base, rarity.id));
                    save();
                    plugin.getLogger().info("Подарок [" + rarity.id + "]: " + base.getBlockX() + " "
                            + base.getBlockY() + " " + base.getBlockZ());
                    if (plugin.getConfig().getBoolean("gifts.announce-coordinates", false)) {
                        Bukkit.broadcast(parse("<gradient:{c1}:{c2}:{c1}:0>🎁 <rarity>: " + base.getBlockX() + " "
                                        + base.getBlockY() + " " + base.getBlockZ() + "</gradient>", rarity, 0f,
                                Placeholder.unparsed("rarity", rarity.name)));
                    }
                }));
    }

    /** Тестовый подарок рядом с игроком. */
    public String spawnTest(Player p, String id) {
        if (rarities.isEmpty()) return "Нет редкостей в конфиге.";
        Rarity r = id == null ? rarities.get(rarities.size() - 1) : findRarity(id);
        if (r == null) {
            StringBuilder sb = new StringBuilder("Нет такой редкости. Доступно:");
            for (Rarity x : rarities) sb.append(' ').append(x.id);
            return sb.toString();
        }
        Location l = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(2.5));
        Location base = new Location(p.getWorld(), l.getBlockX() + 0.5, p.getLocation().getBlockY(), l.getBlockZ() + 0.5);
        spawnGift(base, r);
        gifts.add(new Ref(base, r.id));
        save();
        return "Подарок «" + r.name + "» создан.";
    }

    // ------------------------------------------------------------------ создание модели

    private void spawnGift(Location base, Rarity r) {
        World w = base.getWorld();
        String group = TAG_GROUP + UUID.randomUUID().toString().substring(0, 8);
        boolean glow = plugin.getConfig().getBoolean("gifts.glow-epic-legendary", true) && r.ordinal >= 2;
        Model model = new Model(group, base.clone(), r);

        String modelKey = !r.itemModel.isBlank() ? r.itemModel : plugin.getConfig().getString("gifts.item-model", "");
        if (modelKey != null && !modelKey.isBlank()) {
            ItemStack stack = new ItemStack(Material.PAPER);
            ItemMeta meta = stack.getItemMeta();
            meta.setItemModel(NamespacedKey.fromString(modelKey));
            stack.setItemMeta(meta);
            ItemDisplay d = w.spawn(base, ItemDisplay.class, e -> {
                e.setItemStack(stack);
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                e.setTransformation(packTransform(new Pose(0, 0, 0, 0, 1f, 0)));
                setupDisplay(e, TAG_PART + PACK, group, r, glow);
            });
            model.displays.add(d);
            model.idx.add(PACK);
        } else {
            int ci = Math.min(r.ordinal, BOX.length - 1);
            Material box = BOX[ci][ThreadLocalRandom.current().nextInt(BOX[ci].length)];
            Material ribbon = RIBBON[ci];
            Material accent = ACCENT[ci];
            for (int i = 0; i < PARTS.length; i++) {
                final int idx = i;
                final Part p = PARTS[i];
                BlockDisplay d = w.spawn(base, BlockDisplay.class, e -> {
                    Material mat = p.kind() == 0 ? box : (p.kind() == 1 ? ribbon : accent);
                    e.setBlock(mat.createBlockData());
                    e.setTransformation(transform(p, new Pose(0, 0, 0, 0, 1f, 0)));
                    setupDisplay(e, TAG_PART + idx, group, r, glow && (idx == 0 || idx == 3));
                });
                model.displays.add(d);
                model.idx.add(idx);
            }
        }

        w.spawn(base, Interaction.class, e -> {
            e.setInteractionWidth(1.4f);
            e.setInteractionHeight(1.7f);
            e.setResponsive(true);
            e.addScoreboardTag(TAG_GIFT);
            e.addScoreboardTag(group);
            e.addScoreboardTag(TAG_RARITY + r.id);
        });
        models.put(group, model);
    }

    private void setupDisplay(Display d, String partTag, String group, Rarity r, boolean glow) {
        d.setBrightness(new Display.Brightness(15, 15));
        d.setViewRange(2f);
        d.setInterpolationDuration(6);
        d.addScoreboardTag(partTag);
        d.addScoreboardTag(group);
        d.addScoreboardTag(TAG_RARITY + r.id);
        if (glow) {
            d.setGlowing(true);
            d.setGlowColorOverride(r.color);
        }
    }

    // ------------------------------------------------------------------ реестр моделей (после рестарта / загрузки чанков)

    private void register(Collection<Entity> ents) {
        Map<String, List<Display>> byGroup = new HashMap<>();
        List<Interaction> boxes = new ArrayList<>();
        for (Entity e : ents) {
            if (e instanceof Interaction i && i.getScoreboardTags().contains(TAG_GIFT)) boxes.add(i);
            else if (e instanceof Display d && partIndex(d) >= 0) byGroup.computeIfAbsent(group(d), k -> new ArrayList<>()).add(d);
        }
        Set<String> alive = new HashSet<>();
        for (Interaction i : boxes) {
            String g = group(i);
            alive.add(g);
            if (models.containsKey(g)) continue;
            Model m = new Model(g, i.getLocation(), rarityOf(i));
            for (Display d : byGroup.getOrDefault(g, List.of())) {
                m.displays.add(d);
                m.idx.add(partIndex(d));
            }
            models.put(g, m);
        }
        // осиротевшие детали (хитбокс уже удалён, например сервер выключили во время открытия)
        for (Map.Entry<String, List<Display>> en : byGroup.entrySet()) {
            if (!alive.contains(en.getKey()) && !models.containsKey(en.getKey())) {
                for (Display d : en.getValue()) d.remove();
            }
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        register(e.getEntities());
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            if (en instanceof Interaction i && i.getScoreboardTags().contains(TAG_GIFT)) models.remove(group(i));
        }
    }

    private Rarity rarityOf(Entity e) {
        for (String t : e.getScoreboardTags()) {
            if (t.startsWith(TAG_RARITY)) {
                Rarity r = findRarity(t.substring(TAG_RARITY.length()));
                if (r != null) return r;
            }
        }
        return rarities.get(0);
    }

    private int partIndex(Entity e) {
        for (String t : e.getScoreboardTags()) {
            if (t.startsWith(TAG_PART)) {
                try { return Integer.parseInt(t.substring(TAG_PART.length())); } catch (NumberFormatException ignored) {}
            }
        }
        return -1;
    }

    private String group(Entity e) {
        for (String t : e.getScoreboardTags()) if (t.startsWith(TAG_GROUP)) return t;
        return "";
    }

    // ------------------------------------------------------------------ idle-анимация

    private void animate() {
        step++;
        float spin = step * (float) (Math.PI / 8);   // 22.5 градуса за 5 тиков - плавно, без "рывков"
        Iterator<Model> it = models.values().iterator();
        while (it.hasNext()) {
            Model m = it.next();
            if (m.displays.isEmpty() || !m.displays.get(0).isValid()) { it.remove(); continue; }
            if (m.opening || !playerNear(m.loc, 64)) continue;

            float bob = (float) (0.07 * Math.sin(step * 0.4 + m.phase));
            Pose pose = new Pose(spin, 0, bob, 0, 1f, 0f);
            applyPose(m, pose, pose, 6);   // длительность на 1 тик больше периода: нет остановок между шагами
            ambient(m, spin);
        }
    }

    private boolean playerNear(Location loc, double r) {
        double rr = r * r;
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= rr) return true;
        }
        return false;
    }

    private void applyPose(Model m, Pose top, Pose body, int dur) {
        for (int i = 0; i < m.displays.size(); i++) {
            Display d = m.displays.get(i);
            if (!d.isValid()) continue;
            int idx = m.idx.get(i);
            boolean isTop = idx == PACK || PARTS[idx].top();
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(dur);
            d.setTransformation(partTransform(idx, isTop ? top : body));
        }
    }

    private void ambient(Model m, float spin) {
        World w = m.loc.getWorld();
        int o = m.rarity.ordinal;
        int n = 1 + Math.min(o, 3);
        for (int i = 0; i < n; i++) {
            double a = spin * 1.6 + i * 2 * Math.PI / n;
            Location l = m.loc.clone().add(Math.cos(a) * 0.95, 0.9 + 0.3 * Math.sin(a * 2 + i), Math.sin(a) * 0.95);
            w.spawnParticle(o == 0 ? Particle.SNOWFLAKE : Particle.END_ROD, l, 1, 0, 0, 0, 0);
        }
        if (o >= 2) {
            if (step % 2 == 0) {
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4 + spin * 0.5;
                    w.spawnParticle(Particle.DUST, m.loc.clone().add(Math.cos(a) * 1.15, 0.08, Math.sin(a) * 1.15),
                            1, 0, 0, 0, 0, new Particle.DustOptions(m.rarity.color, 1.1f));
                }
            }
            // световой столб
            w.spawnParticle(Particle.END_ROD, m.loc.clone().add(0, 1.6, 0), 0, 0, 1, 0, 0.1);
        }
        if (o >= 1 && (step + m.phaseInt) % 18 == 0) {
            w.playSound(m.loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, 1.2f + 0.1f * o);
        }
    }

    // ------------------------------------------------------------------ открытие

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof Interaction i && i.getScoreboardTags().contains(TAG_GIFT)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) open(i, e.getPlayer());
        }
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Interaction i && i.getScoreboardTags().contains(TAG_GIFT)
                && e.getDamager() instanceof Player p) {
            e.setCancelled(true);
            open(i, p);
        }
    }

    private void open(Interaction box, Player player) {
        if (!opening.add(box.getUniqueId())) return;
        final UUID boxId = box.getUniqueId();
        final Location base = box.getLocation();
        final World w = base.getWorld();
        final String g = group(box);

        Model found = models.get(g);
        if (found == null) {
            register(w.getNearbyEntities(base, 3, 3, 3));
            found = models.get(g);
        }
        if (found == null) { opening.remove(boxId); return; }

        final Model model = found;
        final Rarity r = model.rarity;
        final int o = r.ordinal;
        box.remove();
        removeGift(base);
        save();
        model.opening = true;

        final float spin0 = step * (float) (Math.PI / 8);
        final UUID pid = player.getUniqueId();
        final Location c = base.clone().add(0, 0.9, 0);
        final ThreadLocalRandom rnd = ThreadLocalRandom.current();

        // лучи света, как при смерти дракона
        final int rayCount = new int[]{10, 16, 26, 40}[Math.min(o, 3)];
        final Vector[] rays = new Vector[rayCount];
        for (int i = 0; i < rayCount; i++) {
            double a = rnd.nextDouble(0, Math.PI * 2);
            double y = rnd.nextDouble(-0.1, 1.0);
            double hr = Math.sqrt(Math.max(0, 1 - y * y));
            rays[i] = new Vector(Math.cos(a) * hr, y, Math.sin(a) * hr);
        }

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                // --- фаза 1: зарядка (0..19)
                if (t == 0) w.playSound(c, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 0.8f);
                if (t < 20) {
                    float p = t / 20f;
                    if (t % 4 == 0) {
                        float amp = 0.01f + 0.05f * p;
                        Pose pose = new Pose(spin0, (float) rnd.nextDouble(-amp, amp), 0.9f * p * p,
                                (float) rnd.nextDouble(-amp, amp), 1f + 0.18f * p, 0f);
                        applyPose(model, pose, pose, 5);
                        w.playSound(c, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 0.7f + 0.2f * (t / 4));
                    }
                    double rad = 1.5 * (1 - p) + 0.2;
                    for (int k = 0; k < 2; k++) {
                        double a = t * 0.6 + k * Math.PI;
                        w.spawnParticle(Particle.END_ROD,
                                c.clone().add(Math.cos(a) * rad, -0.5 + p * 1.2, Math.sin(a) * rad), 1, 0, 0, 0, 0);
                    }
                }

                // --- фаза 2: вспышка (20)
                if (t == 20) {
                    Pose topPose = new Pose(spin0, 0, 0.9f, 0, 0.05f, 1.8f);
                    Pose bodyPose = new Pose(spin0, 0, 0.9f, 0, 0.02f, 0f);
                    applyPose(model, topPose, bodyPose, 8);
                    w.playSound(c, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.4f, 1.1f);
                    w.playSound(c, Sound.BLOCK_BELL_RESONATE, 1.2f, 1.0f + 0.1f * o);
                    if (o >= 2) w.playSound(c, Sound.ITEM_TOTEM_USE, 1f, 1.2f);
                    if (o >= 3) {
                        w.playSound(c, Sound.BLOCK_END_PORTAL_SPAWN, 0.4f, 1.6f);
                        w.strikeLightningEffect(base);
                    }
                    w.spawnParticle(Particle.FIREWORK, c, 60 + 20 * o, 0.3, 0.3, 0.3, 0.25);
                    w.spawnParticle(Particle.END_ROD, c, 50, 0.1, 0.1, 0.1, 0.5);
                    if (o >= 1) w.spawnParticle(Particle.TOTEM_OF_UNDYING, c, 40 + 20 * o, 0.4, 0.5, 0.4, 0.35);
                }

                // лучи + столб света (20..43)
                if (t >= 20 && t < 44) {
                    int j = t - 20;
                    double dist = 0.5 + j * 0.4;
                    for (int i = 0; i < rays.length; i++) {
                        Location pl = c.clone().add(rays[i].clone().multiply(dist));
                        if (o == 0 || i % 2 == 0) w.spawnParticle(Particle.END_ROD, pl, 1, 0, 0, 0, 0);
                        else w.spawnParticle(Particle.DUST, pl, 1, 0, 0, 0, 0, new Particle.DustOptions(r.color, 1.6f));
                    }
                    if (j < 20) {
                        for (int q = 0; q < 3; q++) {
                            w.spawnParticle(Particle.END_ROD, c.clone().add(0, j * 0.7 + q * 0.23, 0), 1, 0, 0, 0, 0);
                        }
                    }
                }

                // --- награда (24)
                if (t == 24) giveLoot(base, Bukkit.getPlayer(pid), r);

                // --- уборка
                if (t == 28) {
                    for (Display d : model.displays) d.remove();
                    models.remove(g);
                }
                if (t >= 46) {
                    opening.remove(boxId);
                    cancel();
                    return;
                }
                t++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void giveLoot(Location base, Player player, Rarity r) {
        List<Material> pool = r.mats.isEmpty() ? rarities.get(0).mats : r.mats;
        if (pool.isEmpty()) return;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Material m = pool.get(rnd.nextInt(pool.size()));
        int max = Math.max(1, Math.min(r.amax, m.getMaxStackSize()));
        int min = Math.max(1, Math.min(r.amin, max));
        int amount = rnd.nextInt(min, max + 1);
        int levels = rnd.nextInt(r.lmin, r.lmax + 1);

        Item item = base.getWorld().dropItem(base.clone().add(0, 1.0, 0), new ItemStack(m, amount));
        item.setVelocity(new Vector(rnd.nextDouble(-0.06, 0.06), 0.38, rnd.nextDouble(-0.06, 0.06)));
        item.setPickupDelay(25);

        if (player == null) return;
        // 20 секунд предмет может подобрать только нашедший
        item.setOwner(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (item.isValid()) item.setOwner(null); }, 400L);

        player.giveExpLevels(levels);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 0.8f);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.3f);
        announceFound(player, r, m, amount, levels);
    }

    // ------------------------------------------------------------------ красивые уведомления

    private Component parse(String tpl, Rarity r, float phase, TagResolver... res) {
        String s = tpl.replace("{c1}", r == null ? "#ffd700" : r.c1)
                .replace("{c2}", r == null ? "#ffffff" : r.c2)
                .replace("{p}", String.format(Locale.ROOT, "%.2f", phase));
        return MM.deserialize(s, res);
    }

    /** Переливающийся action bar: фаза градиента плавно бежит по тексту. */
    private void shimmer(UUID target, String tpl, Rarity r, int ticks, TagResolver res) {
        if (tpl == null || tpl.isBlank()) return;
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t >= ticks) { cancel(); return; }
                float ph = ((t * 0.05f) % 2f) - 1f;
                Component c = parse(tpl, r, ph, res);
                if (target == null) {
                    for (Player pl : Bukkit.getOnlinePlayers()) pl.sendActionBar(c);
                } else {
                    Player pl = Bukkit.getPlayer(target);
                    if (pl == null) { cancel(); return; }
                    pl.sendActionBar(c);
                }
                t += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void announceWave(int count) {
        TagResolver res = Placeholder.unparsed("count", String.valueOf(count));
        for (String line : plugin.getConfig().getStringList("messages.wave-chat")) {
            Bukkit.broadcast(parse(line, null, 0f, res));
        }
        shimmer(null, plugin.getConfig().getString("messages.wave-actionbar", ""), null, 100, res);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 0.7f, 1.3f);
        }
    }

    private void announceFound(Player p, Rarity r, Material m, int amount, int levels) {
        TagResolver res = TagResolver.resolver(
                Placeholder.unparsed("player", p.getName()),
                Placeholder.unparsed("rarity", r.name),
                Placeholder.component("item", Component.translatable(m.translationKey())),
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.unparsed("levels", String.valueOf(levels)),
                Placeholder.unparsed("left", String.valueOf(gifts.size())));

        if (plugin.getConfig().getBoolean("gifts.announce-found", true)) {
            for (String line : plugin.getConfig().getStringList("messages.found-chat")) {
                Bukkit.broadcast(parse(line, r, 0f, res));
            }
        }
        Component title = parse(plugin.getConfig().getString("messages.found-title", "<rarity>"), r, 0f, res);
        Component sub = parse(plugin.getConfig().getString("messages.found-subtitle", ""), r, 0f, res);
        p.showTitle(Title.title(title, sub, Title.Times.times(
                Duration.ofMillis(250), Duration.ofMillis(2200), Duration.ofMillis(600))));
        shimmer(p.getUniqueId(), plugin.getConfig().getString("messages.found-actionbar", ""), r, 80, res);

        if (r.ordinal >= 3) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(p)) other.playSound(other.getLocation(), Sound.BLOCK_BELL_RESONATE, 0.6f, 0.9f);
            }
        }
    }

    // ------------------------------------------------------------------ команды / хранение

    public void list(CommandSender s) {
        s.sendMessage("Активных подарков: " + gifts.size());
        int n = 0;
        for (Ref g : gifts) {
            if (n++ >= 30) { s.sendMessage("..."); break; }
            Location l = g.loc();
            s.sendMessage("[" + g.rarity() + "] " + l.getWorld().getName() + " " + l.getBlockX() + " "
                    + l.getBlockY() + " " + l.getBlockZ());
        }
    }

    public void clearAll() {
        List<Ref> copy = new ArrayList<>(gifts);
        gifts.clear();
        models.clear();
        save();
        for (Ref g : copy) {
            Location l = g.loc();
            World w = l.getWorld();
            w.getChunkAtAsync(l.getBlockX() >> 4, l.getBlockZ() >> 4, false).thenAccept(chunk -> {
                if (chunk == null) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    for (Entity e : w.getNearbyEntities(l, 3, 3, 3)) {
                        if (e.getScoreboardTags().contains(TAG_GIFT) || partIndex(e) >= 0) e.remove();
                    }
                });
            });
        }
    }

    private void removeGift(Location base) {
        gifts.removeIf(g -> g.loc().getWorld().equals(base.getWorld())
                && g.loc().getBlockX() == base.getBlockX()
                && g.loc().getBlockY() == base.getBlockY()
                && g.loc().getBlockZ() == base.getBlockZ());
    }

    private void load() {
        gifts.clear();
        if (!dataFile.exists()) return;
        for (String s : YamlConfiguration.loadConfiguration(dataFile).getStringList("gifts")) {
            String[] p = s.split(",");
            World w = p.length >= 4 ? Bukkit.getWorld(p[0]) : null;
            if (w == null) continue;
            try {
                Location l = new Location(w, Integer.parseInt(p[1]) + 0.5, Integer.parseInt(p[2]), Integer.parseInt(p[3]) + 0.5);
                gifts.add(new Ref(l, p.length >= 5 ? p[4] : "common"));
            } catch (NumberFormatException ignored) {}
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> out = new ArrayList<>();
        for (Ref g : gifts) {
            Location l = g.loc();
            out.add(l.getWorld().getName() + "," + l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ() + "," + g.rarity());
        }
        y.set("gifts", out);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Не удалось сохранить data.yml: " + ex.getMessage());
        }
    }
}
