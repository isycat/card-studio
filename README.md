# cardSTUDIO

Compose Desktop tool that lays out TCG card images on a printable sheet and exports one full-resolution PNG per layer.

The window has a rail of microapps down the left: the Sheet first, then any plugins' tabs, and Settings last. Across
the top is the title bar (on Windows it replaces the system's; elsewhere it sits under it): cardSTUDIO's name, the menu
behind the hamburger (New, Open, Save and Save as, Undo and Redo, and Load plugin), a tab for each document open (every
project open, and what each plugin tab has open, with a dot while unsaved and a × to close it; picking one shows it on
its tab on the rail), then Undo and Redo. Saving shows a brief "Saved" bubble. Several projects can be open at once: New
and Open each open one in a tab of its own (in place of a new project nothing has been done to yet), opening a project
that's open already goes to its tab, and closing a project asks about its unsaved changes first. Closing the last one
leaves a new project open, and closing the window asks about every project with unsaved changes.
The status bar along the bottom says what just happened, in messages that fade, and gives sizes in px and mm: the
selected cards', or the sheet's when none are selected. Before a project has any cards, the sheet offers to add some
and lists the five projects opened most recently, each opening with a click.

## The sheet

- Scale: 4000 px = 89.9 mm (about 1130 DPI, written into each PNG).
- Page: A4 (default), US Letter or custom size, portrait or landscape.
- Layout: across (X) and down (Y) in mm, measured as **pitch** (card to card, edge to same edge; the default, leaving
  3 mm between standard cards) or **spacing** (the gap between neighbouring cards). Spacing below 0, or a pitch
  smaller than the cards, overlaps them. The hint under the fields gives the other measure: the gap or overlap a pitch
  leaves, or the pitch a spacing makes. The block of cards is centred by default and can be placed at any corner or
  edge.
- Every mm field takes a sum as well as a number: `63.5+4` or `(210 - 3*63.5) / 2`, with + - * / (or × ÷) and
  brackets. The sum stays in the field with its result beside it and is saved in the project, so its parts can be
  changed later; pressing Enter twice swaps it for the plain result.
- Card size: with cards selected, the side panel sets their width and height, typed in mm or px (`63.5`, `2825px`, or
  a sum of either), linked to keep their proportions until the link beside them is clicked. Reset gives them back
  their images' own size.
- Fill gaps (under Processing): each card's edge pixels stretch out until they meet the next card's halfway across the
  gap, and a margin (1 mm by default) past the outer cards, so a cut that drifts still lands on the card's colours.
  Rounded corners are squared off first, carrying on the border of the two edges beside them, so the fill meets
  without notches where four corners meet.

## Cards and images

- Add images by drag and drop, Ctrl/Cmd+V or the + beside Cards. Dropping on a card, or a card's add/paste layer
  actions, adds an image to it. An image dragged or copied from a web page keeps its address, and a pasted or dropped
  image address is downloaded; both reload from the web.
- Right-click the sheet for Add images, Paste, Reload all and Reload selected. Right-click a card, in the list or on the
  sheet, for its menu: reload, add or paste a layer, duplicate, export, move, remove.
- Cards reorder by dragging their header in the list, or dragging them onto another slot on the sheet. Ctrl/Cmd+C, X
  and V copy, cut and paste the selected cards.
- Reload from source per image (click its thumbnail), per card (its menu), for selected cards or for all (the sheet's
  menu): files are read again, web images downloaded again. Pasted images have no source file until the project is
  saved.

## Layers

- Layers are tags. Each image on a card has one tag, shown as a pill you can click to change, and every card's image
  with the same tag is exported together. The built-in tags are detected from the pixels: **Color** (opaque colour
  art), **Overlay** (colour with lots of transparency), **White** (white-only mask for white ink) and **Depth** (opaque
  greyscale depth/height/texture map). Custom tags can be made from any pill or the Layers panel, renamed, and deleted
  once unused. Several of a card's images can share a tag: they merge into that tag's sheet in order, bottom first.
- Layers stack in the order of the tag chips above the preview: drag a chip sideways to restack every card, the
  preview and the export alike (the order is saved in the project). Within one tag, a card's images reorder by
  dragging them sideways in the list.
- Layer settings: **opacity**, **dithering** (tones turned into dots, 0.1 mm across by default; on for White by
  default, and opacity thins the dots rather than fading them) and, for a Depth map, its **height** (0.3 mm by
  default). Set them for every card per tag by opening the tag in the Layers panel, and for one card's image in the
  side panel when its card is selected. A card's own setting wins over its tag's; the reset button beside a setting's
  label takes it back to the tag's (or, for a tag, to the default). Only settings that were changed are saved.

## Preview

- The sheet preview zooms (scroll wheel, buttons), pans (drag the paper, or middle-drag anywhere on it), fits the page
  to the view, or shows it 1:1 (one image pixel per screen pixel). Zoomed in past the page's edges, a minimap of the
  whole page outlines the part in view; click or drag in it to move there.
- Millimetre rulers run along the top and left, reading 0,0 at the page's top-left corner (faded where negative), with
  the page's extent shaded and the pointer's position marked on both.
- Measure (M, or the ruler button at the end of the zoom bar) drags a measurement across the sheet, shown in mm and
  px with its across and down parts. Each end snaps to the nearest corner, edge midpoint or centre of a card or the
  page, and Shift keeps it level or upright. It stays until the next one, or until Escape.
- Tag chips choose which layers the preview stacks; white and depth start hidden. The paper button in the zoom bar
  switches between white, grey and black paper so white layers can be seen, and while White is the only layer shown
  the paper is dimmed right down whatever its colour.

## Export and undo

Export, under the card list, writes one PNG per tag across all cards (`color.png`, `depth.png`, `gold-foil.png`), plus
`-page-M` when cards overflow one page. Depth maps are darkened by their height against the tallest, so the depth
sheet's white is the tallest height. The arrow beside the export button has the other ways to export, from plugins,
and exports a single tag.

Every edit can be undone: cards and layers added, removed, moved or retagged, and every setting. Typing in a field is
undone a field at a time, and a reload is never undone.

## Projects

Projects save as `.cshproj` files: YAML of a versioned model (`core/.../ProjectFile.kt`) holding the page, spacing,
custom tags and each card's images with their tags. Images are referenced, not embedded: relative to the project's
folder when they're inside it, absolute otherwise. Pasted images are written as PNGs to `<project>-images/` beside the
project on save, and are file-backed (reloadable) from then on. Web images and images from card files are saved there
too, keeping their address or source path to reload from. An image that's missing when a project opens keeps its
slot as a blank stand-in, marked Missing, and comes back with Reload once the file is there again. Older projects,
called `.chproj`, open the same way, from Open, the recent projects or Explorer; saving one asks where, offering it as a
`.cshproj` beside it.

## Card files

A card exports on its own as a `.cscard` file (Export card… in its menu; with several cards selected, each goes into a
folder you pick). It's YAML of `core/.../CardFile.kt`: the card's size if forced, and each layer's tag, where its image
came from (a file path, a web address, or a pasted image's name) and the image itself as base64 PNG, so the card opens
on any computer. Add `.cscard` files like images, from the + beside Cards, a card's Add layer, or by dropping them: as
new cards, or, onto a card, as more layers, keeping their tags (made in the project if it hasn't got them). Their images
are the card file's own; Reload reads them from their sources again, where those are there. Older card files, called
`.chcard`, open the same way.

## Shortcuts

Every shortcut can be changed in Settings, under Shortcuts: + beside a command records new keys for it, a key's ×
takes it away, and a changed command has a button that puts its defaults back. Only changed shortcuts are saved (in
`~/.cardstudio/preferences.properties`). The defaults, with Cmd in place of Ctrl on macOS:

| Shortcut                        | Action                                            |
|---------------------------------|---------------------------------------------------|
| Ctrl+N                          | New project                                       |
| Ctrl+O                          | Open project                                      |
| Ctrl+S                          | Save                                              |
| Ctrl+Shift+S                    | Save as                                           |
| Ctrl+Z                          | Undo                                              |
| Ctrl+Y, Ctrl+Shift+Z            | Redo                                              |
| Ctrl+Tab, Ctrl+Alt+Right        | Next tab in the title bar, from anywhere          |
| Ctrl+Shift+Tab, Ctrl+Alt+Left   | Previous tab (Ctrl+Tab is Ctrl+Tab on macOS too)  |
| Ctrl+A                          | Select every card                                 |
| Ctrl+C                          | Copy selected cards                               |
| Ctrl+X                          | Cut selected cards                                |
| Ctrl+V                          | Paste copied cards, or images                     |
| Delete, Backspace               | Remove selected cards                             |
| Escape                          | Leave a field, then deselect                      |
| Ctrl+E                          | Export with the export button's first exporter    |
| M                               | Measure                                           |
| Ctrl+0, Ctrl+1                  | Fit the page to the view, actual pixels (1:1)     |
| Ctrl+= or Ctrl+Plus, Ctrl+Minus | Zoom in, zoom out (the number pad's too)          |
| Page Up/Down, Home, End         | Scroll the panel, list or sheet under the pointer |
| Middle-drag                     | Scroll or pan whatever is under the pointer       |

## Plugins and microapps

Each tab on the left rail is a microapp: a screen of its own, with its icon and title. The sheet and the settings are
built in; plugins add more. A plugin is a jar named `<name>.csplugin`, kept in the `plugins` folder beside the exe and
loaded when the app starts. Building the app replaces the plugins it ships there and keeps any others. Load plugin…
(in the title bar's menu, or Settings) copies one into that folder and loads it straight away; Settings lists the plugins,
switches each on or off (an off one stays in the folder, unloaded, and is remembered between runs), removes them and
opens the folder. Older plugins, called `.chplugin`, still load, unless the same plugin is there as a `.csplugin` too,
which is then the one loaded.

A plugin builds against `:plugin-api` (`com.isycat.cardstudio.plugin`): it implements `Plugin`, names that class in
`META-INF/services/com.isycat.cardstudio.plugin.Plugin`, and returns its `MicroApp`s, each a title, an icon and a
composable screen given a `MicroAppHost` (the project in front's name and card count, and the status bar). While its
tab is selected, a microapp can take the keys first, and replace the menu's file items, Undo and Redo with its own.
Each document it has open (`documents`: an id, a name, whether it's unsaved and whether it can be closed) gets a tab in
the title bar; picking one calls `showDocument`, and its × closes it with `closeDocument` once the app has offered to
save it (`saveDocument`). A microapp with one document at a time can name it by `documentName` instead, with a dot while
it `hasUnsavedChanges`, and it gets a tab without a ×. It's loaded in a class loader of its own on top of the app's, so
it uses the app's Compose, Material 3 and icons (`compileOnly`) and must be built with the same Kotlin and Compose
versions. The API's version is `PluginApi.VERSION` (4); a plugin built against a newer one than the app's is refused.

A plugin can also add ways to export (`Exporter`): each has a label, an icon and a `buttonPriority`. The highest takes
the export button, and any less than 1 below it share it, split side by side; the rest go in the menu beside it.
Settings lists them and can override each priority (only an override is saved). An exporter is given an
`ExportHost`: each tag's unified sheet and each card's image per tag (with their depth heights), the layout, a
themed dialog, a progress bar, the status bar and a folder for its own settings. `:example-plugin` is a minimal one,
built as `example.csplugin` and shipped in `app/build/launch4j/plugins` beside the exe.

## Modules

- `core`: layout engine, units, tags and their detection, image loading (PNG, JPEG, WebP), per-tag PNG export and the
  project file model. No Compose dependency.
- `layered-export`: layered `.psd` and `.afphoto` files written from named RGBA layers, for the card editor plugins to
  bundle (pure JVM, no Compose; Zstandard from `io.airlift:aircompressor`).
- `kit-model`: the inline icon markup card text is written in (`IconMarkup`, `[psychic]` and `{T}` tokens), which each
  card plugin configures for its game, and the files cards and their pictures are kept in (`toolkit.files`, the editor module host's). It also reads a plugin's basics (`Basics`, `BasicsStore`): the fonts, symbols and card
  designs a plugin keeps out of its repository, in one bundle that's downloaded once from the web app's storage and
  kept in `~/.cardstudio/basics` (or the folder the `CARDSTUDIO_BASICS` variable names). The storage's address is
  `packsUrl=` in `~/.cardstudio/hosting.properties`, never in a build; without it, a plugin whose bundle isn't there says so
  in its tab. No Compose.
- `card-files`: what a program and the card editor plugins agree on, and all a program needs to print their files: a
  `CardFileType` opens a game's files in the editor and gives their cards' printed layers as pixels, and the services an
  editor asks the program for (`FileQuestions`, `DocumentCommands`, `CardSheet`). An editor leaves out what needs a service
  the program doesn't have.
- `module-link`, `module-loader`, `module-entry`: an editor module as a file of its own, which a program loads as it
  runs. The module has its own Kotlin, Compose and Skia, so the two share no objects and only send messages
  (`module-link`). The program's main calls `loadModules(directory)` of `module-loader` before it opens its window and
  installs what it gives as any other module. Each module is a directory that holds `module.dll` or `libmodule.so`. The
  library exports one function, which calls `openModule` of `module-entry` with the module; everything else in it is
  `internal`, or the release link fails. On Windows the module uses the program's `skiko-windows-x64.dll`, so both must be
  built with the same Skia version; no code in either may use Skia's callbacks (`Drawable`, `RunHandler`), which that DLL
  keeps once for the whole process. The module draws its documents in memory
  and the program shows the picture pixel for pixel in its own window, and sends the module what the person does there:
  a module opens no window, and copies and pastes through the program. In a page a module is a wasm program of its own, `module.js` with its files beside it, whose
  main calls `openModule`; the program loads it with `loadModules(addresses)` after `Product.start` and before it shows, and provides
  `LocalPopupPlaces` round its `BrowserEditor`, so that its menus and dialogs show over the module's documents. While they
  do, a picture of the document stands in for its view. A program and a module can offer each other further services, each a
  `ServiceCodec` (`LoadedModule.service`, `LoadedModule.provide`, `openModule`'s `extra`).
- `kit-editor`: what the card editor plugins share (`com.isycat.cardstudio.kit`), on the ditto parts and the editor module
  host. A game's `CardEditorType` is its file type; each open file is a document in a tab of the program's, which saves and
  undoes it. A game's `CardSession` holds what one open card's editor keeps, and `CardEditorScreen` lays it out: the panels,
  the preview with its zoom and on-card editing, the menus over it and the button that sends the card to the sheet. The
  shared parts are the panels' rows, fields and pickers, the text field that shows markup as icons (`MarkupTextField`,
  with its symbol menu and word suggestions), the card's pictures (`PicturePanels`, `PictureStore`), exports and undo.
  What a platform does its own way (the clipboard, fonts) is in `kit.platform`.
- `kit-testing`: a stand-in for the program, for the plugins' tests: `editorWindow` opens a card's editor in a test window,
  clicks on the card and takes screenshots.
- `app`: Compose Desktop UI (`com.isycat.cardstudio`) built on [compose-lib](https://github.com/isycat/compose-lib).
- `plugin-api`: what a plugin is (`Plugin`, `MicroApp`, `MicroAppHost`, `Exporter`, `ExportHost`), for plugins to
  build against.
- `example-plugin`: the example plugin, shipped as `plugins/example.csplugin`.
- `eufymake-export-plugin`: the eufyMake export plugin, shipped as `plugins/eufymake-export.csplugin`. It writes an
  eufyMake Studio project (`.empf`) for the E1 with each tag a whole-page layer, bottom first, and opens it. Its
  settings (material, quality, print order, where the page goes on the bed and how it's turned, each tag's ink, gloss
  or colour for the depth map) start at plastic, high quality, sequential, landscape (turned anticlockwise) from the
  bed's bottom-right corner and gloss; they're saved in `~/.cardstudio/plugins/com.isycat.cardstudio.eufymake` only
  once changed. Built on
  [eufymake-lib](https://github.com/isycat/eufymake-lib), bundled inside the plugin.
- `eufymake-lib`: git submodule of eufymake-lib's own repository, consumed as a composite build, always at the commit this
  repository pins. Clone with `git clone --recurse-submodules`, or run `git submodule update --init` after cloning.
- `gradle/host.gradle.kts`: the editor host's version. compose-lib has no version of its own here: every module and card
  plugin takes the published one that the host brings.
- `build-logic`: the Gradle setup the card plugins share, a build of its own that each plugin includes from its
  settings (cardSTUDIO's build doesn't use it). `com.isycat.cardstudio.card-plugin-settings` is for a plugin's
  settings: the repositories, and this repository as an included build (from `-PcardStudioDir`, `../card-studio` by
  default). `com.isycat.cardstudio.lint` is for its root: ktlint and detekt for every module, with the plugin's own
  `config/detekt/detekt.yml`. `com.isycat.cardstudio.card-plugin-multiplatform` is for its `:plugin` module: the
  platforms (`cardTargets`), the kit and the tests. `com.isycat.cardstudio.basics`
  is for its `:model` module, whose `basics.txt` names the plugin's bundle: `unpackBasics` writes the bundle's files into
  the plugin's git-ignored `basics/` to edit, `packBasics` makes a new bundle of them, and `check` fails when one of
  them, or any font, is in the repository. Its Kotlin, Compose, ktlint and detekt versions are the root build's, kept in step by hand.

The kit (`kit-model`, `kit-editor`), `card-files`, `layered-export` and the card plugins are Kotlin Multiplatform, built
for Windows, Linux and macOS (Kotlin/Native), the JVM (where their tests run) and, with `-Pbrowser`, the browser
(`wasmJs`). The card plugins are editor modules (`EditorExtension`) for programs built on the ditto editor module host;
this app doesn't load them.

Settings (page, spacing, last folders, recent projects, plugin switches, changed shortcuts) and `crash.log` live in
`~/.cardstudio`.

## Publishing

The modules the card plugins and the programs build with (`kit-model`, `kit-editor`, `card-files`, `layered-export`,
`kit-testing`, `plugin-api`, `studio-shell`) and each plugin's `model`, `render` and `plugin` are published to
repo.isycat.com, where anyone can download them. No package has a plugin's fonts, symbols or card designs: those are in
its bundle (`BasicsStore`).

GitHub Actions publishes them (`.github/workflows/publish.yml` in each repository), with the token in the
`ISYCAT_REPO_MASTER_TOKEN` secret:

- a push to `main` publishes `2.0.0-SNAPSHOT`
- a tag `release-<version>` publishes that version

cardSTUDIO and the plugins are released with the same version: tag cardSTUDIO first, because a plugin's workflow builds
against cardSTUDIO's tag of the same name. compose-lib is published on its own, and its
version is the one the editor host brings (`gradle/host.gradle.kts`).

To try it on one computer: `gradlew publishToMavenLocal -Pbrowser`, and `gradlew -p build-logic publishToMavenLocal` for the
shared Gradle setup, which is a build of its own.

## Building and testing

GitHub Actions runs `build -Pbrowser` (every module, the tests, ktlint and detekt) for each push to dev or main and each
pull request (`.github/workflows/build.yml`).

Builds run on a warm Gradle daemon, so a small change rebuilds in seconds rather than minutes: never pass
`--no-daemon`, or every run starts cold. The daemon quits by itself after 30 idle minutes.

```
gradlew.bat :app:createExe        # the exe (app/build/launch4j/card-studio.exe): while working
gradlew.bat unitTest              # every module's unit tests: while working
gradlew.bat lint                  # ktlint and detekt: before a push
gradlew.bat :app:integrationTest  # the tests that load the shipped plugins: before a push
gradlew.bat ktlintFormat          # fix formatting
gradlew.bat :app:screenshots      # render every screen to app/build/screenshots: only for UI changes, to review them
gradlew.bat :app:zoomBenchmark    # time zooming a full sheet, into app/build/benchmark: only when asked for
gradlew.bat :app:run              # run the app
gradlew.bat :app:packageMsi       # Windows installer
```

The browser target is only there with `-Pbrowser`, so a `check` without it never sets up Node, npm or Yarn. There are no
browser tests: the shared code is tested on the JVM, and what draws cards on Linux too (`linuxX64Test`). macOS code is
compiled on any computer, and linked and run only on a Mac.

A build that another build includes (cardSTUDIO, eufymake-lib and build-logic, when built from a plugin or
card-studio-web) writes to `build/included-by/<including build's folder>-<path hash>/`, so builds that run at the same
time never overwrite each other's files. A build run from its own folder still writes to `build/`.

Full-resolution A4 sheets are about 500 MB in memory while rendering, so run, MSI and exe all use a 4 GB heap cap.

The app keeps its settings, recent projects and logs in `%USERPROFILE%\.cardstudio`, or in the folder the
`cardstudio.configDir` system property names; the tests set it to a fresh folder. An instance started only to check
something (by hand or from a script) is given its own folder under `build\` the same way, so it never changes the
user's settings: the exe takes JVM options from `JAVA_TOOL_OPTIONS`, set for that process only, for example
`JAVA_TOOL_OPTIONS=-Dcardstudio.configDir=<repo>\build\check-config\1`.
