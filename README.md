# kGUI

Embed read-only chest menus in a Java Paper plugin. One listener handles every menu owned by the host plugin. There is no separate installation, command, configuration file, polling task or runtime dependency beyond the server API.

## Add kGUI to a plugin

Build with JDK 25 and `./gradlew clean build publishToMavenLocal`. This produces `build/libs/kgui-0.2.0.jar` and matching sources and Javadoc JARs, and publishes `dev.kwlew:kgui:0.2.0` to your local Maven repository. Keep Paper API compile-only in your host project.

**Gradle with Shadow** (Groovy)

```groovy
repositories { mavenLocal() }
dependencies { implementation 'dev.kwlew:kgui:0.2.0' }
shadowJar {
    relocate 'dev.kwlew.kgui', 'com.example.myplugin.internal.kgui'
}
```

Use your own package in the relocation and deploy the shaded host JAR. For a file dependency, replace the implementation line with `implementation files('libs/kgui-0.2.0.jar')`. If using the standard Gradle jar task without Shadow, add the following alongside the file dependency.

```groovy
tasks.named('jar') {
    from(zipTree('libs/kgui-0.2.0.jar')) {
        include 'dev/kwlew/kgui/**', 'META-INF/LICENSE'
        rename 'LICENSE', 'LICENSE-kgui'
    }
}
```

**Maven** — include this dependency in your host's Maven Shade build. Relocate `dev.kwlew.kgui` into your plugin's private package to isolate different versions.

```xml
<dependency>
    <groupId>dev.kwlew</groupId>
    <artifactId>kgui</artifactId>
    <version>0.2.0</version>
</dependency>
```

## First menu

Use these members in your existing JavaPlugin. Call `showMenu(player)` from your command or interaction handler. Import `dev.kwlew.kgui.*`, `org.bukkit.Material`, `org.bukkit.entity.Player` and `static net.kyori.adventure.text.Component.text`.

```java
private KGui gui;
private Menu menu;

@Override public void onEnable() {
    gui = new KGui(this);
    menu = Menu.chest(text("Welcome"), 3)
            .slot(13, Button.dynamic(s -> Items.named(Material.BOOK,
                    text("Hello, " + s.player().getName()), text("Click to say hi")))
                    .onClick(c -> c.player().sendMessage(text("Hi!"))))
            .slot(22, Button.close(Items.named(Material.BARRIER, text("Close"))))
            .border(Button.of(Items.named(Material.GRAY_STAINED_GLASS_PANE, text(" "))))
            .build();
}

private void showMenu(Player player) {
    gui.open(player, menu);
}

@Override public void onDisable() {
    if (gui != null) gui.close();
}
```

Create one KGui per plugin and reuse built menus. The listener also cleans up on plugin disable. All API calls, renderers and handlers run on the server thread. Each successful open has a separate Session. An offline player or cancelled open returns an empty Optional.

## Large lists and per-player results

Build a layout once and supply a different list for each player. This example uses a snapshot of an in-memory list. The indexed factory builds up to seven buttons per page regardless of the total entry count.

```java
private Menu directoryLayout() {
    return Menu.layout(text("Directory"), ".*******.", "<...x...>")
            .bind('<', Button.previous(Items.named(Material.ARROW, text("Previous"))))
            .bind('>', Button.next(Items.named(Material.ARROW, text("Next"))))
            .bind('x', Button.close(Items.named(Material.BARRIER, text("Close"))))
            .build();
}

private void showDirectory(Player player, Menu layout, java.util.List<String> results) {
    var names = java.util.List.copyOf(results);
    gui.open(player, layout.withContent(names.size(), index -> {
        String name = names.get(index);
        return Button.of(Items.named(Material.PAPER, text(name)))
                .onClick(c -> c.player().sendMessage(text("Selected " + name)));
    }));
}
```

Load data outside the renderer. When asynchronous work finishes, switch to the server thread and check the original session's `isOpen()` before calling `session.content(size, factory)`. The session keeps its page if possible and clamps to the last page when results shrink. Other viewers retain their original lists. Prebuilt buttons can use `content(collection)` or `withContent(collection)`.

## API notes

| Task | API |
| --- | --- |
| Position controls | `Menu.chest(title, rows)` accepts 1–6 rows. Slots start at zero. Place controls and `contentSlots(...)` before `border(button)`. Use `fill(button)` for leftover slots. |
| Draw a layout | `Menu.layout(title, rows...)` takes nine characters per row. Dots are empty, stars are content in reading order, and other symbols need a binding. |
| Show or hide items | `Button.of(item)` takes a snapshot. A `Button.dynamic` renderer can return null or air to hide an item and disable its action. Keep renderers free of side effects. |
| Navigate | `c.open(otherMenu)`, `c.close()`, `c.session().goTo(0)`. Pages start at zero. Navigation arrows hide at the ends. |
| Update a display | `c.refresh()` targets the clicked slot. Use `session.refresh(slot)` for one slot or `session.refresh()` for dynamic and content slots. Both skip unchanged inventory writes. |
| Find a viewer | `gui.current(player)` returns an Optional. Avoid mutating the underlying inventory directly because kGUI caches displayed icons. |
| Clean up | `onClose(session -> ...)` runs synchronously once. Schedule inventory changes from this callback for the next tick. |
| Support older servers | `Items.material("MACE", Material.IRON_AXE)` resolves a newer material with a fallback. |

While open, both inventories block movement, including drags, shift-clicks and hotbar swaps. Ordinary left and right clicks on visible buttons trigger actions. Inspect `c.type()` and `c.slot()` to distinguish them. Actions run next tick and only one click can be pending per session. Closing, changing pages, replacing content, refreshing the entire menu or refreshing the clicked slot invalidates a pending action. Recheck permissions and balances inside actions.

## Compatibility and verification

The baseline is Paper 1.17.1 with Java 16 bytecode, Adventure and the Bukkit main-thread scheduler. Use the runtime required by your server. Plain Spigot and Folia are outside this target.

The library passed API member resolution against Paper 1.17.1, 1.18.2, 1.19.4, 1.20.4, 1.20.6, 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3. This checks binary references only. Live gameplay remains unverified.

Run `./gradlew test` for layout and session tests. To repeat the binary check with JDK 25, set `PAPER_CP` to one Paper API JAR and its dependencies, separated by your platform's classpath separator.

```sh
java -cp "$PAPER_CP" tools/CheckLinks.java build/libs/kgui-0.2.0.jar
```


## Releasing kGUI

See [PUBLISHING.md](PUBLISHING.md) for Maven Central setup, local GPG signing, tag-based GitHub Actions releases and final approval.

## License

kGUI is distributed under the [MIT License](LICENSE). When bundling kGUI in your plugin, include its copyright and permission notice.
