package io.github.rpgclasses.client;

import io.github.rpgclasses.config.ServerConfig;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.ability.UnlockResolver;
import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.definition.Definitions.BranchDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.definition.Definitions.PerkDef;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.progression.ProgressionRules;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.network.Packets.ClassAction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Segunda clase (propuesta_multiclase.md): ocupa el hueco de la subclase. Sin ella, se elige la clase y una de sus ramas;
 * con ella, se sube, se elige el perk de la rama y se reinicia. Todo se envía al servidor, que valida las reglas.
 */
public final class SecondaryClassScreen extends Screen {
    private static final int BUTTON_W = 150;
    private static final int ROW = 22;
    private static final int TOP = 64;

    private final Screen parent;
    private final List<String> classIds = new ArrayList<>();
    /** Clase elegida en el paso 1 (sin segunda clase todavía); null = se está eligiendo la clase. */
    private String pickedClass;
    private int page;
    private int perPage = 1;

    public SecondaryClassScreen(Screen parent) {
        super(Component.translatable("ui.rites_and_paths.secondary.title"));
        this.parent = parent;
    }

    public void onDataChanged() {
        rebuildWidgets();
    }

    private ProgressState state() {
        return ClientHandlers.LOCAL_DATA.state;
    }

    private static DefinitionStore defs() {
        return DefinitionStore.CLIENT;
    }

    private static Component className(String id) {
        return Component.translatable(Ids.langKey("class", id, "name"));
    }

    private static Component branchName(ClassDef c, BranchDef b) {
        return Component.translatable(Ids.langKey("branch", c.id() + "." + b.id(), "name"));
    }

    private static Component perkName(ClassDef c, BranchDef b, PerkDef p) {
        return Component.translatable(Ids.langKey("perk", c.id() + "." + b.id() + "." + p.id(), "name"));
    }

    private String lossPercent() {
        try {
            return Math.round(ServerConfig.RESPEC_XP_LOSS.get() * 100) + "%";
        } catch (IllegalStateException notLoaded) {
            return "33%";
        }
    }

    private void send(ClassAction.Action action, String arg) {
        Net.CHANNEL.sendToServer(new ClassAction(action, arg));
    }

    @Override
    protected void init() {
        ProgressState s = state();
        int left = width / 2 - BUTTON_W / 2;
        int bottom = height - 28;
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.close"), b -> onClose())
                .bounds(width / 2 - 50, bottom, 100, 20).build());
        if (s.classId == null) return;
        if (s.secondaryClassId != null) {
            buildOwned(s, left, bottom);
        } else if (s.subclassId == null && s.basePoints() >= ProgressionRules.SECONDARY_UNLOCK) {
            if (pickedClass == null) buildClassList(s, bottom);
            else buildBranchList(left, bottom);
        }
    }

    // --- Elegir ---

    private void buildClassList(ProgressState s, int bottom) {
        classIds.clear();
        for (String id : defs().classIds()) {
            ClassDef def = defs().classDef(id);
            if (def == null || def.experimental() || id.equals(s.classId)) continue;
            classIds.add(id);
        }
        int cols = Math.max(1, Math.min(3, (width - 20) / (BUTTON_W + 6)));
        int rowsPerPage = Math.max(1, (bottom - TOP - 28) / ROW);
        perPage = cols * rowsPerPage;
        int pages = Math.max(1, (classIds.size() + perPage - 1) / perPage);
        page = Math.min(page, pages - 1);
        int startX = width / 2 - cols * (BUTTON_W + 6) / 2;
        for (int i = page * perPage, n = 0; i < Math.min(classIds.size(), (page + 1) * perPage); i++, n++) {
            String id = classIds.get(i);
            int x = startX + (n % cols) * (BUTTON_W + 6);
            int y = TOP + (n / cols) * ROW;
            addRenderableWidget(Button.builder(className(id), b -> {
                pickedClass = id;
                rebuildWidgets();
            }).bounds(x, y, BUTTON_W, 20).build());
        }
        Button prev = Button.builder(Component.literal("<"), b -> {
            page--;
            rebuildWidgets();
        }).bounds(width / 2 - 150, bottom, 20, 20).build();
        prev.active = page > 0;
        addRenderableWidget(prev);
        Button next = Button.builder(Component.literal(">"), b -> {
            page++;
            rebuildWidgets();
        }).bounds(width / 2 - 126, bottom, 20, 20).build();
        next.active = page < pages - 1;
        addRenderableWidget(next);
    }

    private void buildBranchList(int left, int bottom) {
        ClassDef def = defs().classDef(pickedClass);
        if (def == null) {
            pickedClass = null;
            return;
        }
        int y = TOP;
        for (BranchDef branch : def.branches()) {
            Component label = branchName(def, branch);
            if (!branch.allowedAsSecondary()) label = Component.empty().append(label).append(" ")
                    .append(Component.translatable("ui.rites_and_paths.secondary.not_allowed").withStyle(ChatFormatting.GRAY));
            Button b = Button.builder(label, btn -> confirmChoice(def, branch)).bounds(left, y, BUTTON_W, 20).build();
            b.active = branch.allowedAsSecondary();
            addRenderableWidget(b);
            y += ROW;
        }
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.secondary.back"), b -> {
            pickedClass = null;
            rebuildWidgets();
        }).bounds(width / 2 + 56, bottom, 100, 20).build());
    }

    private void confirmChoice(ClassDef def, BranchDef branch) {
        if (minecraft == null) return;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                send(ClassAction.Action.CHOOSE_SECONDARY, def.id() + "/" + branch.id());
                pickedClass = null;
            }
            minecraft.setScreen(this);
        }, Component.translatable("ui.rites_and_paths.secondary.confirm_title", className(def.id()), branchName(def, branch)),
                Component.translatable("ui.rites_and_paths.secondary.confirm_text", lossPercent())));
    }

    // --- Ya elegida ---

    private void buildOwned(ProgressState s, int left, int bottom) {
        ClassDef def = defs().classDef(s.secondaryClassId);
        if (def == null) return;
        BranchDef branch = def.branch(s.secondaryBranch);
        int y = TOP + 40;
        if (branch != null) {
            Button add = Button.builder(Component.translatable("ui.rites_and_paths.secondary.add"),
                    b -> send(ClassAction.Action.SPEND_SECONDARY, "")).bounds(left, y, BUTTON_W, 20).build();
            add.active = ProgressionRules.checkSpendSecondary(s, def).ok();
            addRenderableWidget(add);
            y += ROW;
            if (ProgressionRules.secondaryPerkPending(s, def)) {
                for (PerkDef perk : branch.perks()) {
                    addRenderableWidget(Button.builder(perkName(def, branch, perk), b -> send(ClassAction.Action.CHOOSE_SECONDARY_PERK, perk.id()))
                            .bounds(left, y, BUTTON_W, 20).build());
                    y += ROW;
                }
            }
        }
        addRenderableWidget(Button.builder(Component.translatable("ui.rites_and_paths.secondary.respec"), b -> confirmRespec())
                .bounds(left, bottom - ROW, BUTTON_W, 20).build());
    }

    private void confirmRespec() {
        if (minecraft == null) return;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            if (yes) send(ClassAction.Action.RESPEC_SECONDARY, "");
            minecraft.setScreen(this);
        }, Component.translatable("ui.rites_and_paths.secondary.respec"),
                Component.translatable("ui.rites_and_paths.respec_text", lossPercent())));
    }

    // --- Dibujo ---

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.help"), width / 2, 24, 0xAAAAAA);
        ProgressState s = state();
        int cx = width / 2;
        if (s.classId == null) {
            g.drawCenteredString(font, Component.translatable("msg.rites_and_paths.result.no_class"), cx, 46, 0xFF8888);
        } else if (s.secondaryClassId != null) {
            renderOwned(g, s, cx);
        } else if (s.subclassId != null) {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.blocked_subclass"), cx, 46, 0xFFCC66);
        } else if (s.basePoints() < ProgressionRules.SECONDARY_UNLOCK) {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.locked"), cx, 46, 0xFFCC66);
        } else if (pickedClass == null) {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.pick_class"), cx, 46, 0xFFFFFF);
        } else {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.pick_branch", className(pickedClass)), cx, 46, 0xFFFFFF);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void renderOwned(GuiGraphics g, ProgressState s, int cx) {
        ClassDef def = defs().classDef(s.secondaryClassId);
        BranchDef branch = def == null ? null : def.branch(s.secondaryBranch);
        if (def == null || branch == null) {
            g.drawCenteredString(font, Component.translatable("msg.rites_and_paths.result.unknown_class"), cx, 46, 0xFF8888);
            return;
        }
        g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.current", className(def.id()), branchName(def, branch)),
                cx, 46, 0xFFFFFF);
        g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.level", s.secondaryLevel,
                Math.min(branch.maxPoints(), ProgressionRules.SECONDARY_MAX), ProgressionRules.secondaryCap(s.basePoints()), s.pointBalance), cx, 58, 0xCCCCCC);
        int y = TOP + 40 + ROW + (ProgressionRules.secondaryPerkPending(s, def) ? branch.perks().size() * ROW : 0);
        if (s.secondaryPerk != null) {
            PerkDef perk = branch.perk(s.secondaryPerk);
            if (perk != null) {
                g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.perk_chosen", perkName(def, branch, perk)), cx, y, 0x88DD88);
                y += 12;
            }
        } else if (ProgressionRules.secondaryPerkPending(s, def)) {
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.perk_pick"), cx, TOP + 28, 0xFFFFFF);
        }
        List<String> actives = UnlockResolver.secondaryActives(def, defs()::abilityDef);
        int[] thresholds = {ProgressionRules.SECONDARY_ACTIVE_1, ProgressionRules.SECONDARY_ACTIVE_2};
        for (int i = 0; i < actives.size(); i++) {
            boolean got = s.secondaryLevel >= thresholds[i];
            g.drawCenteredString(font, Component.translatable("ui.rites_and_paths.secondary.active", thresholds[i],
                    Component.translatable(Ids.langKey("ability", actives.get(i), "name"))).withStyle(got ? ChatFormatting.GREEN : ChatFormatting.GRAY), cx, y, 0xFFFFFF);
            y += 12;
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
