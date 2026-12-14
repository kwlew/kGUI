package dev.kwlew.kgui;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuTest {
    private final Component title = Component.text("Shop");
    private final Button icon = Button.dynamic(s -> null);

    @Test void validatesLayout() {
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title));
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title, "short"));
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title, new String[7]));
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title, "x........").build());
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title, ".........").bind('.', icon));
        assertThrows(IllegalArgumentException.class, () -> Menu.layout(title, ".........").content(List.of(icon)).build());
    }

    @Test void paginatesInReadingOrderAndPreservesButtons() {
        Button last = Button.dynamic(s -> null);
        var entries = new ArrayList<>(List.of(icon, icon, last));
        var builder = Menu.layout(title, "#*.......", ".......*#").bind('#', icon).content(entries);
        Menu menu = builder.build();
        entries.clear();
        builder.bind('#', last).content(List.of());
        assertEquals(2, menu.pages());
        assertSame(icon, menu.at(16, 0));
        assertSame(last, menu.at(1, 1));
        assertNull(menu.at(16, 1));
        assertNull(menu.at(2, 1));
        assertSame(icon, menu.at(0, 1));
        assertSame(icon, menu.at(17, 1));
    }

    @Test void avoidsBlankTrailingPages() {
        var builder = Menu.layout(title, "**.......");
        assertEquals(1, builder.build().pages());
        assertEquals(2, builder.content(Collections.nCopies(4, icon)).build().pages());
    }

    @Test void directSlotsBorderAndFillComposeWithoutOverwritingControls() {
        Button edge = Button.dynamic(s -> null);
        Button filler = Button.dynamic(s -> null);
        var builder = Menu.chest(title, 3).slot(0, icon).contentSlots(11, 10).border(edge).fill(filler);
        var menu = builder.content(List.of(icon, edge)).build();
        assertSame(icon, menu.at(0, 0));
        assertSame(edge, menu.at(9, 0));
        assertSame(icon, menu.at(10, 0));
        assertSame(edge, menu.at(11, 0));
        assertSame(filler, menu.at(12, 0));
        assertSame(edge, menu.at(26, 0));
        assertEquals(2, menu.pageSize());
        assertThrows(IllegalArgumentException.class, () -> builder.slot(10, icon));
        assertThrows(IllegalArgumentException.class, () -> builder.contentSlots(0));
        assertThrows(IndexOutOfBoundsException.class, () -> builder.slot(27, icon));
        assertThrows(IllegalArgumentException.class, () -> menu.withContent(-1, i -> icon));
    }
}
