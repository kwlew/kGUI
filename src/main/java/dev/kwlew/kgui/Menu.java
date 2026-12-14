package dev.kwlew.kgui;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import net.kyori.adventure.text.Component;

/** Immutable chest layout. Dots are empty and stars are paginated content slots. */
public final class Menu {
    final Component title;
    final int size;
    final Consumer<Session> onClose;
    final long refreshMask;
    private final Button[] fixed;
    private final int[] offsets;
    private final Content entries;
    private final int capacity;

    public static Builder layout(Component title, String... rows) {
        return new Builder(title, rows);
    }

    /** Start with a blank chest and use slot, border, fill and contentSlots. */
    public static Builder chest(Component title, int rows) {
        if (rows < 1 || rows > 6) throw new IllegalArgumentException("Expected 1–6 rows");
        String[] pattern = new String[rows];
        Arrays.fill(pattern, ".........");
        return layout(title, pattern);
    }

    private Menu(Builder builder) {
        title = builder.title;
        onClose = builder.onClose;
        size = builder.pattern.length();
        fixed = new Button[size];
        offsets = new int[size];
        Arrays.fill(offsets, -1);
        int count = 0;
        long mask = 0;
        for (int slot = 0; slot < size; slot++) {
            char key = builder.pattern.charAt(slot);
            if (key == '*' || builder.contentSlots.get(slot)) {
                offsets[slot] = count++;
                mask |= 1L << slot;
                continue;
            }
            Button button = builder.slots[slot];
            if (key != '.') {
                button = builder.buttons.get(key);
                if (button == null) throw new IllegalArgumentException("Unbound symbol: " + key);
            }
            fixed[slot] = button != null ? button : builder.filler;
            if (fixed[slot] != null && fixed[slot].dynamic()) mask |= 1L << slot;
        }
        refreshMask = mask;
        capacity = count;
        entries = validate(builder.entries);
    }

    private Menu(Menu template, Content content) {
        title = template.title;
        size = template.size;
        onClose = template.onClose;
        refreshMask = template.refreshMask;
        fixed = template.fixed;
        offsets = template.offsets;
        capacity = template.capacity;
        entries = validate(content);
    }

    private Content validate(Content content) {
        if (capacity == 0 && content.size > 0) {
            throw new IllegalArgumentException("Content requires at least one content slot");
        }
        return content;
    }

    /** Shares the compiled layout with this menu. Only visible entries are requested. */
    public Menu withContent(int size, IntFunction<Button> factory) {
        return new Menu(this, new Content(size, factory));
    }

    public Menu withContent(Collection<Button> buttons) {
        return new Menu(this, Content.copy(buttons));
    }

    public int size() { return size; }
    public int pageSize() { return capacity; }
    public int pages() { return entries.size == 0 ? 1 : 1 + (entries.size - 1) / capacity; }

    Button at(int slot, int page) {
        if (offsets[slot] < 0) return fixed[slot];
        long index = (long) page * capacity + offsets[slot];
        return index < entries.size ? Objects.requireNonNull(entries.factory.apply((int) index)) : null;
    }

    private record Content(int size, IntFunction<Button> factory) {
        Content {
            if (size < 0) throw new IllegalArgumentException("Negative content size");
            Objects.requireNonNull(factory);
        }

        static Content copy(Collection<Button> buttons) {
            List<Button> copy = List.copyOf(buttons);
            return new Content(copy.size(), copy::get);
        }
    }

    public static final class Builder {
        private final Component title;
        private final String pattern;
        private final Map<Character, Button> buttons = new HashMap<>();
        private final Button[] slots;
        private final BitSet contentSlots = new BitSet();
        private Button filler;
        private Content entries = Content.copy(List.of());
        private Consumer<Session> onClose = session -> {};

        private Builder(Component title, String[] rows) {
            this.title = Objects.requireNonNull(title);
            if (rows.length < 1 || rows.length > 6) throw new IllegalArgumentException("Expected 1–6 rows");
            for (String row : rows) {
                if (row.length() != 9) throw new IllegalArgumentException("Expected 9 slots in " + row);
            }
            pattern = String.join("", rows);
            slots = new Button[pattern.length()];
        }

        private void checkEmpty(int slot) {
            Objects.checkIndex(slot, slots.length);
            if (pattern.charAt(slot) != '.' || contentSlots.get(slot) || slots[slot] != null) {
                throw new IllegalArgumentException("Slot already assigned: " + slot);
            }
        }

        public Builder slot(int slot, Button button) {
            checkEmpty(slot);
            slots[slot] = Objects.requireNonNull(button);
            return this;
        }

        /** Reserves zero-based slots in reading order. */
        public Builder contentSlots(int... indices) {
            for (int slot : indices) {
                checkEmpty(slot);
                contentSlots.set(slot);
            }
            return this;
        }

        /** Fills only unassigned edge slots. Call after placing controls. */
        public Builder border(Button button) {
            Objects.requireNonNull(button);
            for (int i = 0; i < slots.length; i++) {
                if (i >= 9 && i < slots.length - 9 && i % 9 != 0 && i % 9 != 8) continue;
                if (pattern.charAt(i) == '.' && !contentSlots.get(i) && slots[i] == null) slots[i] = button;
            }
            return this;
        }

        public Builder fill(Button button) {
            filler = Objects.requireNonNull(button);
            return this;
        }

        public Builder bind(char symbol, Button button) {
            if (symbol == '.' || symbol == '*' || pattern.indexOf(symbol) < 0) {
                throw new IllegalArgumentException("Reserved or unused symbol: " + symbol);
            }
            buttons.put(symbol, Objects.requireNonNull(button));
            return this;
        }

        public Builder content(Collection<Button> buttons) {
            entries = Content.copy(buttons);
            return this;
        }

        public Builder content(int size, IntFunction<Button> factory) {
            entries = new Content(size, factory);
            return this;
        }

        /** Called synchronously during teardown. Schedule inventory changes for the next tick. */
        public Builder onClose(Consumer<Session> handler) {
            onClose = Objects.requireNonNull(handler);
            return this;
        }

        public Menu build() { return new Menu(this); }
    }
}
