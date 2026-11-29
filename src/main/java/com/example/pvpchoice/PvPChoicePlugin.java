package com.example.pvpchoice;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class PvPChoicePlugin extends org.bukkit.plugin.java.JavaPlugin implements Listener {
    private final Map<UUID, Boolean> preferences = new HashMap<>();
    private final Map<UUID, Long> combatExpiry = new HashMap<>();
    private final Set<UUID> awaitingChoice = new HashSet<>();
    private final Map<UUID, UUID> lastOpponent = new HashMap<>();
    private boolean purgeActive = false;
    private BukkitTask combatTicker;
    private Inventory choiceMenu;
    private static final String MENU_TITLE = ChatColor.DARK_GRAY + "Choose your PvP setting";

    @Override public void onEnable() {
        saveDefaultConfig();
        loadPreferences();
        Bukkit.getPluginManager().registerEvents(this, this);
        choiceMenu = Bukkit.createInventory(null, 27, MENU_TITLE);
        choiceMenu.setItem(11, menuItem(Material.IRON_SWORD, "&c&lPvP ON", "&7You can fight and be fought."));
        choiceMenu.setItem(15, menuItem(Material.SHIELD, "&a&lPvP OFF", "&7PvP damage protection enabled."));
        combatTicker = Bukkit.getScheduler().runTaskTimer(this, this::updateCombatBar, 20L, 20L);
        getLogger().info("PvPChoice enabled.");
    }
    @Override public void onDisable() {
        if (combatTicker != null) combatTicker.cancel();
        savePreferences();
    }

    private ItemStack menuItem(Material material, String name, String lore) {
        ItemStack item = new ItemStack(material); ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name)); meta.setLore(List.of(color(lore))); item.setItemMeta(meta); return item;
    }
    private String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
    private boolean isOn(UUID id) { return purgeActive || preferences.getOrDefault(id, getConfig().getBoolean("pvp-default", false)); }
    private void setPreference(UUID id, boolean value) { preferences.put(id, value); savePreferences(); }
    private void loadPreferences() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        var file = new org.bukkit.configuration.file.YamlConfiguration();
        try { file.load(new java.io.File(getDataFolder(), "players.yml")); } catch (Exception ignored) {}
        for (String key : file.getKeys(false)) try { preferences.put(UUID.fromString(key), file.getBoolean(key)); } catch (IllegalArgumentException ignored) {}
    }
    private void savePreferences() {
        var file = new org.bukkit.configuration.file.YamlConfiguration();
        preferences.forEach((id, value) -> file.set(id.toString(), value));
        try { file.save(new java.io.File(getDataFolder(), "players.yml")); } catch (Exception e) { getLogger().warning("Could not save player settings: " + e.getMessage()); }
    }
    private void openChoice(Player p) { awaitingChoice.add(p.getUniqueId()); p.openInventory(choiceMenu); }
    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p=e.getPlayer();
        boolean needsChoice = !preferences.containsKey(p.getUniqueId());
        if (needsChoice) { preferences.put(p.getUniqueId(), getConfig().getBoolean("pvp-default", false)); savePreferences(); }
        if (awaitingChoice.contains(p.getUniqueId())) awaitingChoice.remove(p.getUniqueId());
        // Every player must make an initial choice after this plugin is installed.
        if (needsChoice) Bukkit.getScheduler().runTask(this, () -> openChoice(p));
        p.sendMessage(color("&7Your PvP setting: " + (isOn(p.getUniqueId()) ? "&cON" : "&aOFF") + (purgeActive ? " &4(PURGE OVERRIDE)" : "")));
    }
    @EventHandler public void onInventoryClick(InventoryClickEvent e) {
        if (!MENU_TITLE.equals(e.getView().getTitle())) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getRawSlot()==11) { awaitingChoice.remove(p.getUniqueId()); setPreference(p.getUniqueId(), true); p.closeInventory(); p.sendMessage(color("&cPvP enabled.")); }
        else if (e.getRawSlot()==15) { awaitingChoice.remove(p.getUniqueId()); setPreference(p.getUniqueId(), false); p.closeInventory(); p.sendMessage(color("&aPvP disabled.")); }
    }
    @EventHandler public void onMenuClose(InventoryCloseEvent e) { if (MENU_TITLE.equals(e.getView().getTitle()) && e.getPlayer() instanceof Player p && awaitingChoice.contains(p.getUniqueId())) Bukkit.getScheduler().runTask(this, () -> { if (p.isOnline()) openChoice(p); }); }
    @EventHandler public void onMove(PlayerMoveEvent e) { if (awaitingChoice.contains(e.getPlayer().getUniqueId()) && e.getTo()!=null && (e.getFrom().getX()!=e.getTo().getX() || e.getFrom().getZ()!=e.getTo().getZ())) e.setTo(e.getFrom()); }
    @EventHandler public void onCommandWhileChoosing(PlayerCommandPreprocessEvent e) { if (awaitingChoice.contains(e.getPlayer().getUniqueId()) && !e.getMessage().equalsIgnoreCase("/pvpchoice")) { e.setCancelled(true); e.getPlayer().sendMessage(color("&eChoose PvP ON or OFF first.")); } }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { /* Intentionally allowed while tagged. */ }

    @EventHandler public void onPvPDamage(EntityDamageByEntityEvent e) {
        Player attacker = getPlayerDamager(e.getDamager());
        if (!(e.getEntity() instanceof Player victim) || attacker == null || attacker.equals(victim)) return;
        if (awaitingChoice.contains(attacker.getUniqueId()) || awaitingChoice.contains(victim.getUniqueId()) || !isOn(attacker.getUniqueId()) || !isOn(victim.getUniqueId())) { e.setCancelled(true); return; }
        tagCombat(attacker, victim);
    }
    private Player getPlayerDamager(org.bukkit.entity.Entity entity) {
        if (entity instanceof Player p) return p;
        if (entity instanceof org.bukkit.entity.Projectile projectile && projectile.getShooter() instanceof Player p) return p;
        return null;
    }
    private void tagCombat(Player a, Player b) {
        long end = System.currentTimeMillis() + getConfig().getInt("combat-duration-seconds",60)*1000L;
        combatExpiry.put(a.getUniqueId(), end); combatExpiry.put(b.getUniqueId(), end);
        lastOpponent.put(a.getUniqueId(), b.getUniqueId()); lastOpponent.put(b.getUniqueId(), a.getUniqueId());
        a.sendMessage(color("&cCombat tagged for 60 seconds!")); b.sendMessage(color("&cCombat tagged for 60 seconds!"));
    }
    private void updateCombatBar() {
        long now=System.currentTimeMillis();
        for (UUID id : new HashSet<>(combatExpiry.keySet())) {
            Player p=Bukkit.getPlayer(id); long remaining=(combatExpiry.get(id)-now+999)/1000;
            if (remaining<=0) { combatExpiry.remove(id); lastOpponent.remove(id); if(p!=null) p.sendMessage(color("&aYou are no longer in combat.")); }
            else if (p!=null) p.sendTitle("", color("&cCombat: &f"+remaining+"s"), 0, 20, 0);
        }
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) {
        Player p=e.getPlayer();
        if (combatExpiry.containsKey(p.getUniqueId()) && getConfig().getBoolean("combat-log-penalty",true)) {
            UUID opponentId=lastOpponent.get(p.getUniqueId()); Player opponent=opponentId==null?null:Bukkit.getPlayer(opponentId);
            // Apply the penalty during quit processing so the normal death event/drop handling can run.
            if (p.getHealth() > 0) p.setHealth(0);
            if(opponent!=null) opponent.sendMessage(color("&eYour opponent combat-logged; their death is recorded."));
        }
        combatExpiry.remove(p.getUniqueId()); lastOpponent.remove(p.getUniqueId()); awaitingChoice.remove(p.getUniqueId());
    }
    @EventHandler public void onDeath(PlayerDeathEvent e) { UUID id=e.getEntity().getUniqueId(); combatExpiry.remove(id); lastOpponent.remove(id); }

    private void setPurge(boolean active, CommandSender sender) {
        if (purgeActive==active) { sender.sendMessage(color(active?"&cPurge is already active.":"&aPurge is not active.")); return; }
        purgeActive=active;
        if (getConfig().getBoolean("purge.broadcast",true)) Bukkit.broadcastMessage(color(active?"&4&lPURGE HAS BEGUN! &cPvP is enabled for everyone!":"&a&lPURGE HAS ENDED! &7Saved PvP preferences restored."));
        for (Player p:Bukkit.getOnlinePlayers()) {
            p.sendTitle(color(active?getConfig().getString("purge.title","&4&lPURGE ACTIVE"):getConfig().getString("purge.end-title","&a&lPURGE ENDED")), color(active?getConfig().getString("purge.subtitle","&cPvP is enabled server-wide!"):getConfig().getString("purge.end-subtitle","&7Preferences restored.")),10,70,20);
        }
        if(active && getConfig().getBoolean("purge.thunder-weather",true)) for(World w:Bukkit.getWorlds()) { w.setStorm(true); w.setThundering(true); }
        if(!active) for(World w:Bukkit.getWorlds()) { w.setThundering(false); w.setStorm(false); }
    }
    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        String command=c.getName().toLowerCase(Locale.ROOT);
        if(command.equals("pvpchoice")) { if(s instanceof Player p) openChoice(p); else s.sendMessage("Players only."); return true; }
        if(command.equals("pvp")) {
            if(!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
            if(args.length==0 || args[0].equalsIgnoreCase("status")) { p.sendMessage(color("&7PvP: "+(isOn(p.getUniqueId())?"&cON":"&aOFF")+(purgeActive?" &4(Purge override)":""))); return true; }
            if(purgeActive) { p.sendMessage(color("&cPvP preferences are locked while Purge is active.")); return true; }
            if(args[0].equalsIgnoreCase("on")||args[0].equalsIgnoreCase("off")) { setPreference(p.getUniqueId(),args[0].equalsIgnoreCase("on")); p.sendMessage(color(args[0].equalsIgnoreCase("on")?"&cPvP enabled.":"&aPvP disabled.")); return true; }
            p.sendMessage(color("&eUsage: /pvp [on|off|status]")); return true;
        }
        if(command.equals("pvpadmin")) {
            if(!s.hasPermission("pvpchoice.admin")) { s.sendMessage(color("&cNo permission.")); return true; }
            if(args.length<2) { s.sendMessage("Usage: /pvpadmin <on|off|status|reset> <player>"); return true; }
            Player target=Bukkit.getPlayerExact(args[1]); if(target==null) { s.sendMessage("Player must be online."); return true; }
            switch(args[0].toLowerCase(Locale.ROOT)) {
                case "on" -> { setPreference(target.getUniqueId(),true); target.sendMessage(color("&cAn admin enabled your PvP.")); s.sendMessage("PvP enabled for "+target.getName()); }
                case "off" -> { setPreference(target.getUniqueId(),false); target.sendMessage(color("&aAn admin disabled your PvP.")); s.sendMessage("PvP disabled for "+target.getName()); }
                case "status" -> s.sendMessage(target.getName()+" PvP: "+(isOn(target.getUniqueId())?"ON":"OFF"));
                case "reset" -> { preferences.remove(target.getUniqueId()); savePreferences(); awaitingChoice.add(target.getUniqueId()); openChoice(target); s.sendMessage("Reset choice for "+target.getName()); }
                default -> s.sendMessage("Usage: /pvpadmin <on|off|status|reset> <player>");
            } return true;
        }
        if(command.equals("purge")||command.equals("pure")) {
            if(!s.hasPermission("pvpchoice.admin")) { s.sendMessage(color("&cNo permission.")); return true; }
            if(args.length==0) setPurge(true,s);
            else if(args[0].equalsIgnoreCase("off")) setPurge(false,s);
            else if(args[0].equalsIgnoreCase("status")) s.sendMessage(color(purgeActive?"&cPurge is active.":"&aPurge is inactive."));
            else s.sendMessage("Usage: /purge [off|status]"); return true;
        }
        return false;
    }
}
