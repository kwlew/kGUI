package dev.kwlew.kgui;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.BiFunction;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionTest {
    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> call) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> call.apply(method.getName(), args)));
    }

    // Paper's default item comparison needs a running server and item factory.
    private static final class TestItem extends ItemStack {
        TestItem(Material material) { super(material); }

        @Override public boolean isSimilar(ItemStack other) {
            return other != null && getType() == other.getType();
        }
    }

    private final List<Integer> writes = new ArrayList<>();
    private final Queue<Runnable> tasks = new ArrayDeque<>();

    private Session open(Menu menu) {
        var scheduler = stub(BukkitScheduler.class, (name, args) -> {
            tasks.add((Runnable) args[1]);
            return null;
        });
        var manager = stub(PluginManager.class, (name, args) -> null);
        var inventory = stub(Inventory.class, (name, args) -> {
            if (name.equals("setContents")) fail("Unexpected full inventory write");
            if (name.equals("setItem")) writes.add((Integer) args[0]);
            return name.equals("getViewers") ? List.of() : null;
        });
        var server = stub(Server.class, (name, args) -> switch (name) {
            case "getPluginManager" -> manager;
            case "createInventory" -> inventory;
            case "getScheduler" -> scheduler;
            default -> null;
        });
        var gui = new KGui(stub(Plugin.class, (name, args) -> server));
        var player = stub(Player.class, (name, args) -> switch (name) {
            case "getServer" -> server;
            case "isOnline" -> true;
            default -> null;
        });
        var view = new Session(gui, player, menu);
        view.activate();
        return view;
    }

    @Test void pagesAreIndependentAndFailedRendersPreserveTheLastPage() {
        var stone = Button.of(new TestItem(Material.STONE));
        var broken = Button.dynamic(s -> { throw new IllegalStateException("Render failed"); });
        var menu = Menu.layout(Component.empty(), "*........").content(List.of(stone, stone, broken)).build();
        var first = open(menu);
        var second = open(menu);
        assertTrue(first.next());
        assertEquals(0, second.page());
        assertThrows(IllegalStateException.class, first::next);
        assertEquals(1, first.page());
        assertTrue(first.previous());
        assertFalse(first.previous());
    }

    @Test void navigationHidesUnavailableActions() {
        var arrow = new TestItem(Material.ARROW);
        var menu = Menu.layout(Component.empty(), "<*......>")
                .bind('<', Button.previous(arrow)).bind('>', Button.next(arrow))
                .content(List.of(Button.of(arrow), Button.of(arrow))).build();
        var view = open(menu);
        view.click(0, ClickType.LEFT);
        assertTrue(tasks.isEmpty());
        view.click(8, ClickType.LEFT);
        tasks.remove().run();
        assertEquals(1, view.page());
        view.click(8, ClickType.RIGHT);
        assertTrue(tasks.isEmpty());
        view.click(0, ClickType.RIGHT);
        tasks.remove().run();
        assertEquals(0, view.page());
    }

    @Test void defersOnlyVisibleCurrentClicksAndClosesOnce() {
        List<String> events = new ArrayList<>();
        var button = Button.dynamic(s -> new TestItem(Material.STONE)).onClick(c -> events.add("click"));
        var hidden = Button.dynamic(s -> null).onClick(c -> fail());
        var menu = Menu.layout(Component.empty(), "*h.......")
                .bind('h', hidden).content(List.of(button, button))
                .onClose(s -> events.add("close")).build();
        var view = open(menu);
        view.click(-1, ClickType.LEFT);
        view.click(9, ClickType.LEFT);
        view.click(0, ClickType.SHIFT_LEFT);
        view.click(1, ClickType.LEFT);
        assertTrue(tasks.isEmpty());
        view.click(0, ClickType.LEFT);
        view.click(0, ClickType.RIGHT);
        assertEquals(1, tasks.size());
        assertTrue(view.next());
        assertFalse(view.next());
        tasks.remove().run();
        assertTrue(events.isEmpty());
        view.click(0, ClickType.RIGHT);
        tasks.remove().run();
        view.click(0, ClickType.LEFT);
        view.close();
        view.close();
        tasks.remove().run();
        assertEquals(List.of("click", "close"), events);
    }

    @Test void onlyVisibleEntriesAreRequestedAndRefreshWritesOnlyChanges() {
        var requested = new ArrayList<Integer>();
        var stone = Button.of(new TestItem(Material.STONE));
        var menu = Menu.chest(Component.empty(), 6)
                .contentSlots(10, 11, 53).fill(stone)
                .content(1_000_000, i -> {
                    requested.add(i);
                    return stone;
                }).build();
        var view = open(menu);
        assertEquals(List.of(0, 1, 2), requested);
        assertEquals(54, writes.size());
        writes.clear();
        requested.clear();
        view.refresh(53);
        assertEquals(List.of(2), requested);
        assertTrue(writes.isEmpty());
        view.goTo(menu.pages() - 1);
        assertEquals(List.of(2, 999_999), requested);
        assertEquals(List.of(11, 53), writes);
        view.content(List.of(stone));
        assertEquals(0, view.page());
        assertEquals(1, view.menu().pages());
        assertEquals(333_334, menu.pages());
    }

    @Test void identicalIconsCanChangeActionsWithoutWrites() {
        var stone = Button.of(new TestItem(Material.STONE));
        var calls = new ArrayList<String>();
        var view = open(Menu.layout(Component.empty(), "*........")
                .content(List.of(stone.onClick(c -> fail()))).build());
        writes.clear();
        view.content(List.of(stone.onClick(c -> calls.add("new"))));
        assertTrue(writes.isEmpty());
        view.click(0, ClickType.LEFT);
        tasks.remove().run();
        assertEquals(List.of("new"), calls);
    }

    @Test void targetedRefreshSkipsOtherRenderersAndKeepsUnrelatedClicks() {
        int[] calls = new int[2];
        var view = open(Menu.chest(Component.empty(), 1)
                .slot(0, Button.dynamic(s -> {
                    calls[0]++;
                    return new TestItem(Material.STONE);
                }).onClick(c -> calls[1]++))
                .slot(1, Button.dynamic(s -> new TestItem(Material.ARROW))).build());
        writes.clear();
        view.click(0, ClickType.LEFT);
        view.refresh(1);
        tasks.remove().run();
        assertArrayEquals(new int[]{1, 1}, calls);
        view.click(0, ClickType.LEFT);
        view.refresh(0);
        tasks.remove().run();
        assertArrayEquals(new int[]{2, 1}, calls);
        assertTrue(writes.isEmpty());
    }

    @Test void failedContentReplacementDoesNotPublishPartialChanges() {
        var stone = Button.of(new TestItem(Material.STONE));
        var menu = Menu.layout(Component.empty(), "**.......").content(List.of(stone)).build();
        var view = open(menu);
        writes.clear();
        assertThrows(IllegalStateException.class, () -> view.content(2, i -> {
            if (i == 1) throw new IllegalStateException();
            return Button.of(new TestItem(Material.ARROW));
        }));
        assertSame(menu, view.menu());
        assertTrue(writes.isEmpty());
    }
}
