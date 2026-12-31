package pl.major.cwm;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public class CWM extends JavaPlugin implements Listener {
    private static final String PERM = "customs_weapong_major";
    private static final double DAMAGE = 1.75;   // +75%
    private static final double SPEED = 0.9;     // predkosc latania

    private NamespacedKey key;
    private final Map<UUID, Boolean> flying = new HashMap<>(); // poprzednie allowFlight
    private final Map<UUID, Long> noFall = new HashMap<>();

    // Wlasny holder, zeby rozpoznac nasze menu
    private static class Menu implements InventoryHolder {
        Inventory inv;
        public Inventory getInventory() { return inv; }
    }

    @Override
    public void onEnable() {
        key = new NamespacedKey(this, "weapon");
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::tick, 1L, 1L);
    }

    @Override
    public void onDisable() {
        for (Player p : getServer().getOnlinePlayers()) stopFlying(p);
    }

    private static Component text(String s, NamedTextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false);
    }

    private ItemStack poseidon() {
        ItemStack item = new ItemStack(Material.TRIDENT);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text("Trójząb Posejdona", NamedTextColor.AQUA).decorate(TextDecoration.BOLD));
        meta.lore(List.of(
                text("Broń władcy mórz i oceanów.", NamedTextColor.GRAY),
                Component.empty(),
                text("⚔ +75% obrażeń", NamedTextColor.RED),
                text("🌊 Przytrzymaj SHIFT, aby latać", NamedTextColor.BLUE),
                text("⚡ Trafienie rzutem przyzywa piorun", NamedTextColor.YELLOW),
                text("↩ Zawsze do ciebie wraca", NamedTextColor.GREEN)));
        meta.addEnchant(Enchantment.LOYALTY, 3, true);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, "poseidon");
        item.setItemMeta(meta);
        return item;
    }

    private boolean isPoseidon(ItemStack item) {
        return item != null && item.hasItemMeta() && "poseidon".equals(
                item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p) || !p.hasPermission(PERM)) return true;
        Menu menu = new Menu();
        menu.inv = getServer().createInventory(menu, 27, text("Customowe bronie", NamedTextColor.DARK_AQUA));
        menu.inv.setItem(13, poseidon());
        menu.inv.setItem(10, weapon(Material.BOW, "staff", "Różdżka Gandalfa", NamedTextColor.WHITE, "Lewy klik: białe tornado", "Strzały zostawiają światło"));
        menu.inv.setItem(12, weapon(Material.DIAMOND_SWORD, "katana", "Katana Majora", NamedTextColor.LIGHT_PURPLE, "Prawy klik: fioletowy doskok"));
        menu.inv.setItem(14, weapon(Material.NETHERITE_SWORD, "flamberg", "Flamberg Ognia", NamedTextColor.RED, "Prawy klik: ognisty pierścień"));
        p.openInventory(menu.inv);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        if (e.getRawSlot() >= 0 && e.getRawSlot() < 27 && e.getCurrentItem() != null
                && e.getWhoClicked() instanceof Player p && p.hasPermission(PERM)) {
            p.getInventory().addItem(e.getCurrentItem().clone());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        boolean melee = e.getDamager() instanceof Player p
                && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && isPoseidon(p.getInventory().getItemInMainHand());
        boolean thrown = e.getDamager() instanceof Trident t && isPoseidon(t.getItemStack());
        if (melee || thrown) e.setDamage(e.getDamage() * DAMAGE);
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof Trident t) || !isPoseidon(t.getItemStack())) return;
        if (!(e.getHitEntity() instanceof LivingEntity target)) return;
        // tick pozniej, zeby najpierw weszly obrazenia od trojzeba
        getServer().getScheduler().runTaskLater(this,
                () -> target.getWorld().strikeLightning(target.getLocation()), 1L);
    }

    // ===== NOWE BRONIE =====
    private final Map<String, Long> cooldown = new HashMap<>();

    private ItemStack weapon(Material type, String id, String name, NamedTextColor color, String... lore) {
        ItemStack item = new ItemStack(type);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(name, color).decorate(TextDecoration.BOLD));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(text(l, NamedTextColor.GRAY));
        lines.add(text("Stworzony przez Majora", NamedTextColor.GOLD));
        meta.lore(lines);
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private String id(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return "";
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(key, PersistentDataType.STRING, "");
    }

    private boolean ready(Player p, String id, int seconds) {
        long now = System.currentTimeMillis();
        String k = p.getUniqueId() + id;
        long left = cooldown.getOrDefault(k, 0L) - now;
        if (left > 0) {
            p.sendActionBar(text("Poczekaj " + (left / 1000 + 1) + " s", NamedTextColor.RED));
            return false;
        }
        cooldown.put(k, now + seconds * 1000L);
        return true;
    }

    private void hurtAround(Player p, Location at, double radius, double damage, double lift, int fire) {
        for (Entity en : at.getWorld().getNearbyEntities(at, radius, radius + 1, radius)) {
            if (!(en instanceof LivingEntity t) || en.equals(p) || en instanceof ArmorStand) continue;
            t.damage(damage, p);
            if (lift > 0) t.setVelocity(new Vector(0, lift, 0));
            if (fire > 0) t.setFireTicks(fire);
        }
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        String w = id(e.getItem());
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean left = e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK;
        if (w.equals("staff") && left && ready(p, w, 10)) tornado(p);
        if (w.equals("katana") && right && ready(p, w, 5)) dash(p);
        if (w.equals("flamberg") && right && ready(p, w, 8)) fireRing(p);
    }

    private void tornado(Player p) {
        Location c = p.getLocation();
        Vector step = c.getDirection().setY(0);
        if (step.lengthSquared() < 0.01) step = new Vector(0, 0, 1);
        final Vector move = step.normalize().multiply(0.3);
        c.add(move.clone().multiply(8));
        new BukkitRunnable() {
            int t = 0;
            public void run() {
                if (t++ >= 80) { cancel(); return; }
                c.add(move);
                for (double y = 0; y < 6; y += 0.25) {
                    double r = 0.4 + y * 0.4;
                    for (int arm = 0; arm < 3; arm++) {
                        double a = t * 0.5 + y * 1.6 + arm * Math.PI * 2 / 3;
                        Location l = c.clone().add(Math.cos(a) * r, y, Math.sin(a) * r);
                        c.getWorld().spawnParticle(Particle.CLOUD, l, 1, 0, 0, 0, 0);
                        if (arm == 0) c.getWorld().spawnParticle(Particle.END_ROD, l, 1, 0, 0, 0, 0.01);
                    }
                }
                if (t % 10 == 0) {
                    hurtAround(p, c, 3, 3, 0.9, 0);
                    c.getWorld().playSound(c, Sound.ENTITY_BREEZE_SHOOT, 1f, 0.6f);
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void dash(Player p) {
        p.setVelocity(p.getLocation().getDirection().multiply(1.8).setY(0.25));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.6f);
        Particle.DustOptions dust = new Particle.DustOptions(Color.PURPLE, 1.8f);
        noFall.put(p.getUniqueId(), System.currentTimeMillis() + 4000);
        new BukkitRunnable() {
            int t = 0;
            public void run() {
                if (t++ >= 10 || !p.isOnline()) { cancel(); return; }
                Location l = p.getLocation().add(0, 1, 0);
                p.getWorld().spawnParticle(Particle.DUST, l, 25, 0.5, 0.5, 0.5, 0, dust);
                p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, l, 1);
                hurtAround(p, l, 1.8, 6, 0, 0);
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void fireRing(Player p) {
        Location c = p.getLocation();
        c.getWorld().playSound(c, Sound.ITEM_FIRECHARGE_USE, 1.5f, 0.6f);
        new BukkitRunnable() {
            double r = 1;
            public void run() {
                if (r > 6) { cancel(); hurtAround(p, c, 6, 7, 0.5, 80); return; }
                for (int i = 0; i < 48; i++) {
                    double a = Math.PI * 2 * i / 48;
                    c.getWorld().spawnParticle(Particle.FLAME, c.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 3, 0.05, 0.2, 0.05, 0.01);
                }
                r += 0.5;
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onStaffShot(EntityShootBowEvent e) {
        if (!id(e.getBow()).equals("staff")) return;
        Entity arrow = e.getProjectile();
        new BukkitRunnable() {
            int t = 0;
            public void run() {
                if (t++ > 100 || !arrow.isValid() || arrow.getVelocity().lengthSquared() < 0.01) { cancel(); return; }
                arrow.getWorld().spawnParticle(Particle.END_ROD, arrow.getLocation(), 8, 0.15, 0.15, 0.15, 0.01);
                arrow.getWorld().spawnParticle(Particle.GLOW, arrow.getLocation(), 4, 0.25, 0.25, 0.25, 0);
            }
        }.runTaskTimer(this, 1L, 1L);
    }

    private void tick() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (!p.isSneaking() || !isPoseidon(p.getInventory().getItemInMainHand())
                    || p.getGameMode() == GameMode.SPECTATOR) {
                stopFlying(p);
                continue;
            }
            flying.computeIfAbsent(p.getUniqueId(), id -> p.getAllowFlight());
            p.setAllowFlight(true); // zeby serwer nie wyrzucil za latanie
            Vector dir = p.getLocation().getDirection();
            p.setVelocity(dir.clone().multiply(SPEED));
            p.setFallDistance(0);

            Location behind = p.getLocation().add(0, 1, 0).subtract(dir.clone().multiply(1.2));
            p.getWorld().spawnParticle(Particle.SPLASH, behind, 80, 0.4, 0.4, 0.4, 0.1);
            p.getWorld().spawnParticle(Particle.FALLING_WATER, behind, 40, 0.5, 0.5, 0.5);
            p.getWorld().spawnParticle(Particle.BUBBLE_POP, behind, 30, 0.3, 0.3, 0.3, 0.02);
        }
    }

    private void stopFlying(Player p) {
        Boolean before = flying.remove(p.getUniqueId());
        if (before == null) return;
        p.setAllowFlight(before);
        noFall.put(p.getUniqueId(), System.currentTimeMillis() + 6000);
    }

    @EventHandler
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL
                && noFall.getOrDefault(e.getEntity().getUniqueId(), 0L) > System.currentTimeMillis()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stopFlying(e.getPlayer());
    }
}
