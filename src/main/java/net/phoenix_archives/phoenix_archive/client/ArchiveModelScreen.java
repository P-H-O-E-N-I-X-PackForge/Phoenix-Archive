package net.phoenix_archives.phoenix_archive.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.phoenixvine.wiki.client.model.ClickActions;
import net.phoenixvine.wiki.client.model.ModelSpec;
import net.phoenixvine.wiki.client.model.ModelViews;
import net.phoenixvine.wiki.theme.PhoenixTheme;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Settings for one 3D model in an entry. Changes apply as they are made. */
public class ArchiveModelScreen extends Screen {

    private static final int PANEL_W = 250;
    private static final int HEADER_H = 20;
    private static final int ROW_H = 16;
    private static final int LIST_ROWS = 10;

    private static final int[] HEIGHTS = { 80, 120, 160, 220 };
    private static final float[] ZOOMS = { 0.75f, 1f, 1.25f, 1.5f, 2f };
    private static final float[] OPACITIES = { 1f, 0.75f, 0.5f, 0.25f };
    private static final int[] TINTS = { 0xFFFFFF, 0xFF6666, 0x66FF66, 0x6699FF, 0xFFCC55, 0x888888 };

    private record Row(String label, String value, Runnable action) {}

    private final Screen parent;
    private final Consumer<String> onSave;
    private List<String> lines;
    /** -1 while a block is being chosen or a new one has no model yet. */
    private int index = -1;
    private ModelSpec spec;

    private final List<Row> rows = new ArrayList<>();
    private String pickTitle;
    private List<String> options;
    private Consumer<String> onPick;
    private EditBox input;
    private String filter = "";
    private int scroll;

    public ArchiveModelScreen(Screen parent, String content, Consumer<String> onSave) {
        super(Component.literal("3D Model"));
        this.parent = parent;
        this.onSave = onSave;
        this.lines = new ArrayList<>(Arrays.asList(content.replace("\r", "").split("\n", -1)));
        if (blocks().isEmpty()) spec = new ModelSpec();
    }

    /** Opens straight onto an existing block. */
    public ArchiveModelScreen(Screen parent, String content, int block, Consumer<String> onSave) {
        this(parent, content, onSave);
        select(block);
    }

    private List<int[]> blocks() {
        return ModelSpec.find(lines.toArray(String[]::new));
    }

    private void select(int block) {
        index = block;
        int[] range = blocks().get(block);
        spec = ModelSpec.parse(lines.toArray(String[]::new), range[0], range[1]);
    }

    private void save() {
        if (spec.model.isEmpty()) return;
        List<String> block = Arrays.asList(spec.serialize().split("\n"));
        if (index < 0) {
            if (!lines.get(lines.size() - 1).isBlank()) lines.add("");
            lines.addAll(block);
            index = blocks().size() - 1;
        } else {
            int[] range = blocks().get(index);
            List<String> old = lines.subList(range[0], range[1] + 1);
            old.clear();
            old.addAll(block);
        }
        onSave.accept(String.join("\n", lines));
    }

    private void remove() {
        int[] range = blocks().get(index);
        lines.subList(range[0], range[1] + 1).clear();
        onSave.accept(String.join("\n", lines));
        onClose();
    }

    private static <T> T next(List<T> values, T current) {
        return values.get((values.indexOf(current) + 1) % values.size());
    }

    private void set(Runnable change) {
        change.run();
        save();
        rebuildWidgets();
    }

    private void shift(int direction) {
        ModelSpec.Moved moved = ModelSpec.move(String.join("\n", lines), index, direction);
        lines = new ArrayList<>(Arrays.asList(moved.content().split("\n", -1)));
        index = moved.block();
        onSave.accept(moved.content());
        rebuildWidgets();
    }

    private void buildRows() {
        rows.clear();
        if (spec == null) {
            rows.add(new Row("+ New model", "", () -> {
                spec = new ModelSpec();
                rebuildWidgets();
            }));
            List<int[]> blocks = blocks();
            String[] all = lines.toArray(String[]::new);
            for (int i = 0; i < blocks.size(); i++) {
                int at = i;
                rows.add(new Row("Model " + (i + 1), ModelSpec.parse(all, blocks.get(i)[0], blocks.get(i)[1]).model,
                        () -> {
                            select(at);
                            rebuildWidgets();
                        }));
            }
            return;
        }

        rows.add(new Row("Model", spec.model.isEmpty() ? "choose..." : spec.model,
                () -> pick("Choose model", ModelViews.catalog(), id -> spec.model = id)));
        rows.add(new Row("Height", String.valueOf(spec.height), () -> set(() -> spec.height = next(
                Arrays.stream(HEIGHTS).boxed().toList(), spec.height))));
        rows.add(new Row("Zoom", Math.round(spec.zoom * 100) + "%", () -> set(() -> spec.zoom = next(
                List.of(ZOOMS[0], ZOOMS[1], ZOOMS[2], ZOOMS[3], ZOOMS[4]), spec.zoom))));
        rows.add(new Row("Rotation", spec.rotate ? "Free" : "Locked", () -> set(() -> spec.rotate = !spec.rotate)));
        rows.add(new Row("Active", spec.active ? "On" : "Off", () -> set(() -> spec.active = !spec.active)));
        rows.add(new Row("Opacity", Math.round(spec.opacity * 100) + "%", () -> set(() -> spec.opacity = next(
                List.of(OPACITIES[0], OPACITIES[1], OPACITIES[2], OPACITIES[3]), spec.opacity))));
        rows.add(new Row("Tint", String.format("#%06X", spec.tint), () -> set(() -> spec.tint = next(
                Arrays.stream(TINTS).boxed().toList(), spec.tint))));

        rows.add(new Row("Align", spec.align, () -> set(() -> {
            spec.align = next(List.of("left", "center", "right"), spec.align);
            if (!spec.align.equals("center") && spec.width == 0) spec.width = spec.height;
        })));

        int colon = spec.click.indexOf(':');
        String type = colon < 0 ? spec.click : spec.click.substring(0, colon);
        String target = colon < 0 ? "" : spec.click.substring(colon + 1);
        rows.add(new Row("On click", type.isEmpty() ? "nothing" : type, () -> {
            List<String> types = new ArrayList<>();
            types.add("");
            types.addAll(ClickActions.all().keySet());
            set(() -> spec.click = next(types, type));
        }));
        ClickActions.Action action = ClickActions.all().get(type);
        if (action != null && action.hasTarget()) {
            rows.add(new Row("Target", target.isEmpty() ? "not set" : target, () -> pick("Target for " + type,
                    action.options() == null ? null : action.options().get(), value -> spec.click = type + ":" + value)));
        }
        if (index >= 0) {
            rows.add(new Row("Move up", "", () -> shift(-1)));
            rows.add(new Row("Move down", "", () -> shift(1)));
            rows.add(new Row("§cRemove model", "", this::remove));
        }
    }

    /** Lists options, or asks for free text when there are none to list. */
    private void pick(String title, Collection<String> choices, Consumer<String> then) {
        pickTitle = title;
        options = choices == null ? null : List.copyOf(choices);
        onPick = then;
        filter = "";
        scroll = 0;
        rebuildWidgets();
    }

    private void choose(String value) {
        Consumer<String> then = onPick;
        onPick = null;
        set(() -> then.accept(value));
    }

    private List<String> shown() {
        String needle = filter.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).contains(needle)).toList();
    }

    private int panelHeight() {
        int body = onPick == null ? rows.size() * ROW_H : 20 + (options == null ? 0 : LIST_ROWS * ROW_H);
        return HEADER_H + body + 20;
    }

    private int left() {
        return (width - PANEL_W) / 2;
    }

    private int top() {
        return (height - panelHeight()) / 2;
    }

    @Override
    protected void init() {
        ArchivePalette.refresh(PhoenixTheme.current());
        buildRows();
        input = null;
        if (onPick == null) return;
        input = new EditBox(font, left() + 6, top() + HEADER_H + 4, PANEL_W - 12, 14, Component.empty());
        input.setMaxLength(256);
        input.setValue(filter);
        input.setResponder(value -> {
            filter = value;
            scroll = 0;
        });
        addRenderableWidget(input);
        setInitialFocus(input);
    }

    private int indexAt(double mx, double my, int from, int count) {
        if (mx < left() + 2 || mx >= left() + PANEL_W - 2 || my < from) return -1;
        int at = (int) (my - from) / ROW_H;
        return at < count ? at : -1;
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mx, int my, float partial) {
        int x = left(), y = top(), h = panelHeight();
        g.fill(0, 0, width, height, ArchivePalette.BG_SCRIM);
        g.fill(x, y, x + PANEL_W, y + h, ArchivePalette.PANEL);
        g.renderOutline(x, y, PANEL_W, h, ArchivePalette.BORDER_LIT);
        g.fill(x + 1, y + HEADER_H - 1, x + PANEL_W - 1, y + HEADER_H, ArchivePalette.BORDER);
        g.fill(x + 1, y + h - 16, x + PANEL_W - 1, y + h - 15, ArchivePalette.BORDER);
    }

    private void line(GuiGraphics g, int y, boolean hovered, String label, String value) {
        int x = left();
        if (hovered) {
            g.fill(x + 2, y, x + PANEL_W - 2, y + ROW_H, ArchivePalette.withAlpha(ArchivePalette.BORDER_LIT, 0x38));
        }
        g.drawString(font, label, x + 8, y + 4, hovered ? ArchivePalette.TERM_BRIGHT : ArchivePalette.TEXT_DIM, false);
        g.drawString(font, font.plainSubstrByWidth(value, PANEL_W - 90), x + 82, y + 4, ArchivePalette.TEXT, false);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int x = left(), y = top();
        g.drawString(font, onPick == null ? "3D Model" : pickTitle, x + 8, y + 6, ArchivePalette.TERM, false);

        if (onPick == null) {
            int from = y + HEADER_H + 2;
            int hovered = indexAt(mx, my, from, rows.size());
            for (int i = 0; i < rows.size(); i++) {
                line(g, from + i * ROW_H, i == hovered, rows.get(i).label(), rows.get(i).value());
            }
        } else if (options != null) {
            List<String> list = shown();
            int from = y + HEADER_H + 22;
            int hovered = indexAt(mx, my, from, Math.min(LIST_ROWS, list.size() - scroll));
            for (int i = 0; i < LIST_ROWS && scroll + i < list.size(); i++) {
                int ry = from + i * ROW_H;
                if (i == hovered) {
                    g.fill(x + 2, ry, x + PANEL_W - 2, ry + ROW_H,
                            ArchivePalette.withAlpha(ArchivePalette.BORDER_LIT, 0x38));
                }
                g.drawString(font, font.plainSubstrByWidth(list.get(scroll + i), PANEL_W - 16), x + 8, ry + 4,
                        ArchivePalette.TEXT, false);
            }
        }
        String hint = onPick != null && options == null ? "Enter to confirm · Esc to go back" : "Esc to go back";
        g.drawString(font, hint, x + 8, y + panelHeight() - 11, ArchivePalette.TEXT_FAINT, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && onPick == null) {
            int at = indexAt(mx, my, top() + HEADER_H + 2, rows.size());
            if (at >= 0) {
                rows.get(at).action().run();
                return true;
            }
        } else if (button == 0 && options != null) {
            List<String> list = shown();
            int at = indexAt(mx, my, top() + HEADER_H + 22, Math.min(LIST_ROWS, list.size() - scroll));
            if (at >= 0) {
                choose(list.get(scroll + at));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (onPick == null || options == null) return false;
        scroll = Math.max(0, Math.min(shown().size() - LIST_ROWS, scroll - (int) Math.signum(dy) * 3));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (onPick != null && options == null && (key == 257 || key == 335)) {
            choose(input.getValue().trim());
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        if (onPick != null) {
            onPick = null;
            rebuildWidgets();
            return;
        }
        minecraft.setScreen(parent);
    }
}
