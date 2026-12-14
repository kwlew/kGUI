package dev.kwlew.kgui;

import java.util.Collection;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** A single player's view. All operations run on the server thread. Pages are zero-based. */
public final class Session implements InventoryHolder, AutoCloseable {
    final KGui owner;
    private final Player player;
    private Menu menu;
    private final Inventory inventory;
    private final Button[] visible;
    private final ItemStack[] icons;
    private final Button[] stagedButtons;
    private final ItemStack[] stagedIcons;
    private long revision;
    private int page;
    private boolean active;
    private boolean rendering;
    private int pendingSlot = -1;

    Session(KGui owner, Player player, Menu menu) {
        this.owner = owner;
        this.player = player;
        this.menu = menu;
        inventory = player.getServer().createInventory(this, menu.size, menu.title);
        visible = new Button[menu.size];
        icons = new ItemStack[menu.size];
        stagedButtons = new Button[menu.size];
        stagedIcons = new ItemStack[menu.size];
        render((1L << menu.size) - 1);
    }

    @Override public Inventory getInventory() { return inventory; }
    public Player player() { return player; }
    public Menu menu() { return menu; }
    public int page() { return page; }
    public boolean isOpen() { return active; }
    public boolean hasNext() { return page + 1 < menu.pages(); }
    public boolean hasPrevious() { return page > 0; }
    public boolean next() { return goTo(page + 1); }
    public boolean previous() { return goTo(page - 1); }

    public boolean goTo(int target) {
        if (!active || target < 0 || target >= menu.pages() || target == page) return false;
        update(menu, target);
        return true;
    }

    /** Changes only this viewer's entries, preserving the page when possible. */
    public void content(Collection<Button> buttons) {
        if (active) replace(menu.withContent(buttons));
    }

    public void content(int size, IntFunction<Button> factory) {
        if (active) replace(menu.withContent(size, factory));
    }

    private void replace(Menu replacement) {
        update(replacement, Math.min(page, replacement.pages() - 1));
    }

    private void update(Menu replacement, int target) {
        Menu oldMenu = menu;
        int oldPage = page;
        menu = replacement;
        page = target;
        try {
            refresh();
        } catch (RuntimeException | Error failure) {
            menu = oldMenu;
            page = oldPage;
            throw failure;
        }
    }

    /** Re-evaluates dynamic and content slots. Fixed decorations are skipped. */
    public void refresh() {
        if (active) {
            render(menu.refreshMask);
            revision++;
        }
    }

    public void refresh(int slot) {
        Objects.checkIndex(slot, menu.size);
        if (active) {
            render(menu.refreshMask & (1L << slot));
            if (pendingSlot == slot) revision++;
        }
    }

    // A chest has at most 54 slots. Stage the entire change before publishing any
    // writes so an exception in a button factory leaves the previous page usable.
    private void render(long mask) {
        if (rendering) throw new IllegalStateException("Cannot refresh from a button renderer");
        rendering = true;
        long changed = 0;
        try {
            for (long bits = mask; bits != 0; bits &= bits - 1) {
                int slot = Long.numberOfTrailingZeros(bits);
                Button button = menu.at(slot, page);
                if (button == visible[slot] && (button == null || !button.dynamic())) continue;
                ItemStack item = button == null ? null : button.render(this, icons[slot]);
                stagedIcons[slot] = item;
                stagedButtons[slot] = item == null ? null : button;
                changed |= 1L << slot;
            }
            for (long bits = changed; bits != 0; bits &= bits - 1) {
                int slot = Long.numberOfTrailingZeros(bits);
                ItemStack item = stagedIcons[slot];
                if (icons[slot] != item) {
                    inventory.setItem(slot, item);
                    icons[slot] = item;
                }
                // Identical icons can still represent different actions.
                visible[slot] = stagedButtons[slot];
            }
        } finally {
            rendering = false;
            for (long bits = changed; bits != 0; bits &= bits - 1) {
                int slot = Long.numberOfTrailingZeros(bits);
                stagedIcons[slot] = null;
                stagedButtons[slot] = null;
            }
        }
    }

    void activate() { active = true; }

    void finish() {
        if (!active) return;
        active = false;
        owner.remove(this);
        menu.onClose.accept(this);
    }

    void click(int slot, ClickType type) {
        if (!active || pendingSlot >= 0 || slot < 0 || slot >= visible.length) return;
        if (type != ClickType.LEFT && type != ClickType.RIGHT) return;
        long frame = revision;
        if (visible[slot] == null) return;
        Consumer<Button.Click> action = visible[slot].action();
        if (action == null) return;

        // Inventory transitions are unsafe during InventoryClickEvent. Drop stale clicks.
        pendingSlot = slot;
        owner.defer(() -> {
            pendingSlot = -1;
            if (active && revision == frame && player.isOnline()) {
                action.accept(new Button.Click(this, slot, type));
            }
        });
    }

    @Override public void close() {
        if (!active) return;
        try {
            if (inventory.getViewers().contains(player)) player.closeInventory();
        } finally {
            finish();
        }
    }
}
