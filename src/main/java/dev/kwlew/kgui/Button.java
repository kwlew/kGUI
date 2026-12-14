package dev.kwlew.kgui;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/** A reusable icon and its optional click handler. Renderers should be side-effect free. */
public final class Button {
    private final ItemStack snapshot;
    private final Function<Session, ItemStack> icon;
    private final Consumer<Click> action;

    private Button(ItemStack snapshot, Function<Session, ItemStack> icon, Consumer<Click> action) {
        this.snapshot = snapshot;
        this.icon = icon;
        this.action = action;
    }

    /** Takes a snapshot so later edits to the original item cannot affect the menu. */
    public static Button of(ItemStack item) {
        return new Button(item.clone(), null, null);
    }

    /** Hidden on the first page. */
    public static Button previous(ItemStack item) {
        ItemStack snapshot = item.clone();
        return dynamic(s -> s.hasPrevious() ? snapshot : null).onClick(c -> c.session().previous());
    }

    /** Hidden on the last page. */
    public static Button next(ItemStack item) {
        ItemStack snapshot = item.clone();
        return dynamic(s -> s.hasNext() ? snapshot : null).onClick(c -> c.session().next());
    }

    public static Button close(ItemStack item) {
        return of(item).onClick(c -> c.session().close());
    }

    /** Returning null or air hides the button and disables its action. */
    public static Button dynamic(Function<Session, ItemStack> icon) {
        return new Button(null, Objects.requireNonNull(icon), null);
    }

    /** Returns a new button. Only ordinary left and right clicks trigger actions. */
    public Button onClick(Consumer<Click> action) {
        return new Button(snapshot, icon, Objects.requireNonNull(action));
    }

    boolean dynamic() { return icon != null; }

    ItemStack render(Session session, ItemStack previous) {
        ItemStack item = dynamic() ? icon.apply(session) : snapshot;
        if (item == null || item.getType().isAir()) return null;
        return item.equals(previous) ? previous : item.clone();
    }

    Consumer<Click> action() {
        return action;
    }

    public record Click(Session session, int slot, ClickType type) {
        public Player player() { return session.player(); }
        public void close() { session.close(); }
        public void open(Menu menu) { session.owner.open(player(), menu); }
        public void refresh() { session.refresh(slot); }
    }
}
