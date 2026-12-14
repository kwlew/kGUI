# kGUI

[![Maven Central](https://img.shields.io/maven-central/v/dev.kwlew/kgui?label=Maven%20Central&color=2563eb)](https://central.sonatype.com/artifact/dev.kwlew/kgui)
[![Javadoc](https://img.shields.io/badge/Javadoc-1.0.0-2563eb)](https://javadoc.io/doc/dev.kwlew/kgui/1.0.0)
[![License](https://img.shields.io/badge/license-MIT-16803c)](LICENSE)

**Chest menus for Paper plugins.** Build a menu once and open it for multiple players. Each player gets their own inventory, page, and click handlers. Bundle kGUI inside your plugin so server owners only install one JAR.

- Arrange buttons by slot number or draw the inventory with nine-character rows.
- Build buttons for the visible page on demand, even when the list has thousands of entries.
- Refresh a single slot or the whole menu. kGUI skips unchanged inventory writes.
- Handle clicks without writing inventory listeners. One listener serves all menus in your plugin.

[Installation](#installation) · [First menu](#first-menu) · [Pagination](#pagination) · [API guide](#api-guide) · [Compatibility](#compatibility)

## Installation

Add **`dev.kwlew:kgui:1.0.0`** from Maven Central. Keep your Paper API dependency `compileOnly` in Gradle or `provided` in Maven. kGUI uses the Adventure classes supplied by Paper.

The Gradle examples assume your project already applies [Shadow](https://gradleup.com/shadow/). Replace `com.example.myplugin` with your plugin's package to isolate your copy of kGUI.

### Gradle Kotlin DSL

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("dev.kwlew:kgui:1.0.0")
}

tasks.shadowJar {
    relocate("dev.kwlew.kgui", "com.example.myplugin.internal.kgui")
}
```

<details>
<summary>Gradle Groovy DSL</summary>

```groovy
repositories {
    mavenCentral()
}

dependencies {
    implementation 'dev.kwlew:kgui:1.0.0'
}

shadowJar {
    relocate 'dev.kwlew.kgui', 'com.example.myplugin.internal.kgui'
}
```

</details>

<details>
<summary>Maven</summary>

Add this to `<dependencies>`.

```xml
<dependency>
    <groupId>dev.kwlew</groupId>
    <artifactId>kgui</artifactId>
    <version>1.0.0</version>
</dependency>
```

Add this relocation inside the `<configuration>` of your [Maven Shade Plugin](https://maven.apache.org/plugins/maven-shade-plugin/) execution.

```xml
<relocations>
    <relocation>
        <pattern>dev.kwlew.kgui</pattern>
        <shadedPattern>com.example.myplugin.internal.kgui</shadedPattern>
    </relocation>
</relocations>
```

</details>

Build with `./gradlew shadowJar` or `mvn package` and deploy the **shaded plugin JAR**. Keep the original `dev.kwlew.kgui` imports in your Java code. No kGUI entry is needed in `plugin.yml`.

## First menu

This example adds a `/menu` command to a Paper plugin. The compass shows the viewer's coordinates. Clicking it refreshes just that slot, and the barrier closes the menu.

```java
package com.example.myplugin;

import dev.kwlew.kgui.Button;
import dev.kwlew.kgui.Items;
import dev.kwlew.kgui.KGui;
import dev.kwlew.kgui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import static net.kyori.adventure.text.Component.text;

public final class MyPlugin extends JavaPlugin {
    private KGui gui;

    @Override
    public void onEnable() {
        gui = new KGui(this);

        Button compass = Button.dynamic(session -> {
            var pos = session.player().getLocation();
            String xyz = pos.getBlockX() + ", " + pos.getBlockY() + ", " + pos.getBlockZ();
            return Items.named(Material.COMPASS, text(xyz), text("Click to refresh"));
        }).onClick(click -> click.refresh());

        Menu menu = Menu.chest(text("Your location"), 3)
                .slot(13, compass)
                .slot(22, Button.close(Items.named(Material.BARRIER, text("Close"))))
                .border(Button.of(Items.named(Material.GRAY_STAINED_GLASS_PANE, text(" "))))
                .build();

        getCommand("menu").setExecutor((sender, command, label, args) -> {
            if (sender instanceof Player player) gui.open(player, menu);
            return true;
        });
    }

    @Override
    public void onDisable() {
        if (gui != null) gui.close();
    }
}
```

Register the command in your plugin's `src/main/resources/plugin.yml`. If you already have a plugin descriptor, merge the `menu` entry into its `commands` section.

```yaml
name: MyPlugin
version: '1.0.0'
main: com.example.myplugin.MyPlugin
api-version: '1.17'
commands:
  menu:
    description: Show your current coordinates
```

## Pagination

A layout can double as a reusable template. Here each `*` holds one name, `.` leaves a slot empty, and the other symbols map to controls. The arrows hide automatically at the first and last pages.

```java
private Menu directoryLayout() {
    return Menu.layout(text("Directory"),
                    ".*******.",
                    ".*******.",
                    "<...x...>")
            .bind('<', Button.previous(Items.named(Material.ARROW, text("Previous"))))
            .bind('>', Button.next(Items.named(Material.ARROW, text("Next"))))
            .bind('x', Button.close(Items.named(Material.BARRIER, text("Close"))))
            .build();
}
```

Add these methods to the plugin above. Build the layout once in `onEnable()` and pass it to `showDirectory` with each player's results.

```java
private void showDirectory(Player player, Menu layout, java.util.List<String> results) {
    var names = java.util.List.copyOf(results);
    Menu directory = layout.withContent(names.size(), index -> {
        String name = names.get(index);
        return Button.of(Items.named(Material.PAPER, text(name)))
                .onClick(click -> click.player().sendMessage(text("Selected " + name)));
    });
    gui.open(player, directory);
}
```

The list snapshot copies the names once. Opening the menu creates at most **14 buttons** for the visible entries. The indexed factory runs again when those entries refresh, so keep database and network calls outside it.

To update an open menu, call `session.content(size, factory)` or `session.content(buttons)`. Only that viewer's results change. The session keeps its page when possible and moves to the last available page if the list shrinks.

## API guide

A `Menu` describes the layout. A `Session` tracks one player's open view. Create one `KGui` per plugin and use it on the server thread.

| Task | How |
| --- | --- |
| Place buttons | `Menu.chest(title, rows)` accepts 1–6 rows. Slots start at zero. Place controls and `contentSlots(...)` before `border(button)`. Use `fill(button)` for remaining slots. |
| Reuse an icon | `Button.of(item)` takes a snapshot. Use `Button.dynamic(session -> ...)` for viewer-specific items. Return `null` or air to hide a button and disable its action. |
| Find the current view | `gui.current(player)` returns an `Optional<Session>`. So does `gui.open(player, menu)`, which returns empty for an offline player or a cancelled open. |
| Navigate | Use `click.open(otherMenu)`, `click.close()`, or `click.session().goTo(0)`. Page indices start at zero. |
| Refresh | `click.refresh()` updates the clicked slot. Use `session.refresh(slot)` for a specific slot or `session.refresh()` for all dynamic and content slots. |
| Handle closing | `onClose(session -> ...)` runs once during teardown. Schedule any inventory changes from that callback for the next tick. |
| Use newer materials | `Items.material("MACE", Material.IRON_AXE)` falls back to an item available on older servers. |

### Clicks and inventory safety

- While the menu is open, kGUI blocks item movement in both inventories, including drags, shift-clicks, and hotbar swaps. Only ordinary left and right clicks trigger button actions.
- Actions run on the next tick. Each session accepts one pending click. Closing, changing pages, replacing content, or refreshing the clicked slot cancels that action. Recheck permissions and balances before applying a purchase.
- After asynchronous work, return to the server thread and check the original session's `isOpen()` before updating it. Keep renderers free of side effects and use the refresh methods so the displayed icons and click actions stay in sync.

## Compatibility

kGUI targets **Paper 1.17.1 and later** using Adventure and the Bukkit main-thread scheduler. The library uses Java 16 bytecode. Run the Java version required by your server. Plain Spigot and Folia are unsupported.

The 1.0.0 JAR passed API linkage checks against Paper 1.17.1, 1.18.2, 1.19.4, 1.20.4, 1.20.6, 1.21.1, 1.21.11, 26.1.2, 26.2, and 26.3. These checks verify binary references. Live gameplay testing remains unverified.

## Building from source

Use JDK 25 and the included Gradle wrapper. The following command runs the tests and creates the library, sources, and Javadoc JARs in `build/libs/`.

```sh
./gradlew clean build -PreleaseVersion=1.0.0
```

To check compatibility with another server version, set `PAPER_CP` to that Paper API JAR and its dependencies, then run the included checker.

```sh
java -cp "$PAPER_CP" tools/CheckLinks.java build/libs/kgui-1.0.0.jar
```

## License

[MIT](LICENSE) © 2026 kwlew. Include the copyright and permission notice when redistributing kGUI in your plugin.
