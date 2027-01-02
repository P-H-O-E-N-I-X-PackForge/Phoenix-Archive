package net.phoenix_archives.phoenix_archive.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.phoenix_archives.phoenix_archive.api.ConditionNodeAdapter;
import net.phoenix_archives.phoenix_archive.api.LoreDataLoader;
import net.phoenix_archives.phoenix_archive.api.LoreEntry;
import net.phoenixvine.wiki.client.model.ModelSpec;
import net.phoenixvine.wiki.client.model.ModelViews;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Lets operators angle and configure models while reading an entry. */
public final class ArchiveModelEditing implements ModelViews.Editor {

    private static final Gson GSON = ConditionNodeAdapter.register(new GsonBuilder().setPrettyPrinting()).create();

    @Override
    public boolean canEdit(Screen screen) {
        var player = Minecraft.getInstance().player;
        return screen instanceof ArchiveScreen archive && archive.shownEntry() != null && player != null &&
                player.hasPermissions(2);
    }

    @Override
    public void openSettings(Screen screen, ModelSpec spec, int occurrence) {
        LoreEntry entry = ((ArchiveScreen) screen).shownEntry();
        int block = find(entry.content(), spec, occurrence);
        if (block < 0) return;
        String id = entry.id();
        Minecraft.getInstance().setScreen(new ArchiveModelScreen(screen, entry.content(), block,
                text -> save((ArchiveScreen) screen, id, text)));
    }

    @Override
    public void saveAngle(Screen screen, ModelSpec spec, int occurrence, float yaw, float pitch) {
        LoreEntry entry = ((ArchiveScreen) screen).shownEntry();
        int block = find(entry.content(), spec, occurrence);
        if (block < 0) return;
        String[] lines = entry.content().replace("\r", "").split("\n", -1);
        int[] range = ModelSpec.find(lines).get(block);
        ModelSpec changed = ModelSpec.parse(lines, range[0], range[1]);
        changed.yaw = yaw;
        changed.pitch = pitch;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > range[0] && i <= range[1]) continue;
            if (out.length() > 0 || i > 0) out.append('\n');
            out.append(i == range[0] ? changed.serialize() : lines[i]);
        }
        save((ArchiveScreen) screen, entry.id(), out.toString());
    }

    private boolean unsaved;

    @Override
    public void move(Screen screen, ModelSpec spec, int occurrence, int direction, String align) {
        LoreEntry entry = ((ArchiveScreen) screen).shownEntry();
        int block = find(entry.content(), spec, occurrence);
        if (block < 0) return;
        String[] lines = entry.content().replace("\r", "").split("\n", -1);
        int[] range = ModelSpec.find(lines).get(block);
        ModelSpec changed = ModelSpec.parse(lines, range[0], range[1]);
        if (align != null) {
            changed.align = align;
            if (!align.equals("center") && changed.width == 0) changed.width = changed.height;
        }
        java.util.List<String> edited = new java.util.ArrayList<>(java.util.Arrays.asList(lines));
        java.util.List<String> old = edited.subList(range[0], range[1] + 1);
        old.clear();
        old.addAll(java.util.Arrays.asList(changed.serialize().split("\n")));
        String content = String.join("\n", edited);
        if (direction != 0) content = ModelSpec.move(content, block, direction).content();
        if (content.equals(entry.content())) return;

        // Shown at once, written to disk when the button is released
        LoreEntry updated = withContent(entry, content);
        LoreDataLoader.LORE_ENTRIES.put(ResourceLocation.fromNamespaceAndPath("phoenix_archive", entry.id()), updated);
        ((ArchiveScreen) screen).refreshSelectedEntry(updated);
        unsaved = true;
    }

    @Override
    public void finishMove(Screen screen) {
        if (!unsaved) return;
        unsaved = false;
        LoreEntry entry = ((ArchiveScreen) screen).shownEntry();
        save((ArchiveScreen) screen, entry.id(), entry.content());
    }

    private static LoreEntry withContent(LoreEntry old, String content) {
        return new LoreEntry(old.id(), old.title(), old.category(), content, old.iconItem(), old.questId(),
                old.lockedContent(), old.voiceLine(), old.conditionTree(), old.order(), old.backgroundShader(),
                old.hidden(), old.hiddenUntilId());
    }

    /** The index of the nth block with these settings, or -1 if it is not in the entry's main text. */
    private static int find(String content, ModelSpec spec, int occurrence) {
        String[] lines = content.replace("\r", "").split("\n", -1);
        List<int[]> blocks = ModelSpec.find(lines);
        int seen = 0;
        for (int i = 0; i < blocks.size(); i++) {
            ModelSpec other = ModelSpec.parse(lines, blocks.get(i)[0], blocks.get(i)[1]);
            if (other.serialize().equals(spec.serialize()) && ++seen == occurrence) return i;
        }
        return -1;
    }

    private static void save(ArchiveScreen screen, String id, String content) {
        LoreEntry old = LoreDataLoader.LORE_ENTRIES.values().stream().filter(e -> e.id().equals(id)).findFirst()
                .orElse(null);
        if (old == null) return;
        LoreEntry entry = new LoreEntry(old.id(), old.title(), old.category(), content, old.iconItem(), old.questId(),
                old.lockedContent(), old.voiceLine(), old.conditionTree(), old.order(), old.backgroundShader(),
                old.hidden(), old.hiddenUntilId());
        Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("config/phoenix_archive/lore");
        try {
            Files.createDirectories(folder);
            try (Writer writer = Files.newBufferedWriter(folder.resolve(id + ".json"))) {
                GSON.toJson(entry, writer);
            }
            LoreDataLoader.LORE_ENTRIES.put(ResourceLocation.fromNamespaceAndPath("phoenix_archive", id), entry);
            screen.refreshSelectedEntry(entry);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
