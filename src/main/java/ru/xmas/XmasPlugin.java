package ru.xmas;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class XmasPlugin extends JavaPlugin {

    private WinterManager winter;
    private GiftManager gifts;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        winter = new WinterManager(this);
        gifts = new GiftManager(this);
        winter.start();
        gifts.start();
        getLogger().info("XmasGifts включён.");
    }

    @Override
    public void onDisable() {
        if (gifts != null) gifts.save();
    }

    public World world() {
        return Bukkit.getWorld(getConfig().getString("world", "world"));
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String sub = a.length == 0 ? "help" : a[0].toLowerCase();
        switch (sub) {
            case "spawn" -> {
                gifts.spawnWave();
                s.sendMessage("Волна подарков запущена.");
            }
            case "test" -> {
                if (s instanceof org.bukkit.entity.Player pl) {
                    s.sendMessage(gifts.spawnTest(pl, a.length > 1 ? a[1] : null));
                } else {
                    s.sendMessage("Только для игроков.");
                }
            }
            case "clear" -> {
                gifts.clearAll();
                s.sendMessage("Все подарки удаляются.");
            }
            case "list" -> gifts.list(s);
            case "reload" -> {
                reloadConfig();
                gifts.buildLoot();
                s.sendMessage("Конфиг перезагружен (интервал волн меняется только после рестарта).");
            }
            default -> s.sendMessage("/xmasgift <spawn|test [редкость]|clear|list|reload>");
        }
        return true;
    }
}
