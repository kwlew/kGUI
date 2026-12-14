package dev.kwlew.kgui;

import java.util.*;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;

/** Create once in onEnable. Call all methods on the server thread. */
public final class KGui implements Listener, AutoCloseable {
    private final Plugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();
    private boolean closed;

    public KGui(Plugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /** Returns empty for offline players or if another plugin cancels the open. */
    public Optional<Session> open(Player player, Menu menu) {
        if (closed) throw new IllegalStateException("kGUI is shut down");
        if (!player.isOnline()) return Optional.empty();
        Session session = new Session(this, player, menu);
        if (player.openInventory(session.getInventory()) == null) return Optional.empty();
        Session old = sessions.put(player.getUniqueId(), session);
        session.activate();
        if (old != null) old.finish();
        return Optional.of(session);
    }

    public Optional<Session> current(Player player) {
        return Optional.ofNullable(sessions.get(player.getUniqueId()));
    }

    void remove(Session session) {
        sessions.remove(session.player().getUniqueId(), session);
    }

    void defer(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }

    private Session owned(InventoryEvent event) {
        if (sessions.isEmpty()) return null;
        // Avoid creating block-state snapshots for unrelated inventories.
        return event.getInventory().getHolder(false) instanceof Session session && session.owner == this
                ? session : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Session session = owned(event);
        if (session == null) return;
        boolean allowed = !event.isCancelled();
        event.setCancelled(true);
        if (allowed && event.getWhoClicked() == session.player()) {
            session.click(event.getRawSlot(), event.getClick());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (owned(event) != null) event.setCancelled(true);
    }

    @EventHandler public void onClose(InventoryCloseEvent event) {
        Session session = owned(event);
        if (session != null && event.getPlayer() == session.player()) session.finish();
    }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        current(event.getPlayer()).ifPresent(Session::finish);
    }

    @EventHandler public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == plugin) close();
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        for (Session session : List.copyOf(sessions.values())) {
            try {
                session.close();
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "Error closing kGUI menu", ex);
            }
        }
        HandlerList.unregisterAll(this);
    }
}
