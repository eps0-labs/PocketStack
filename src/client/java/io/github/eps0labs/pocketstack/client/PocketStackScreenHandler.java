package io.github.eps0labs.pocketstack.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.eps0labs.pocketstack.PocketStack;
import io.github.eps0labs.pocketstack.config.PinnedSlotsStore;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;

import java.util.Objects;
import java.util.function.Consumer;

public final class PocketStackScreenHandler {
    private static final int BUTTON_SIZE = 18;
    private static final int DEFAULT_INVENTORY_WIDTH = 176;
    // Vanilla Recipe Book button is 20x18 at (leftPos + 104, height / 2 - 22) -> right edge at leftPos + 124.
    // Anchor our 18x18 Quick Stack button 4 px to its right at (leftPos + 128, height / 2 - 22).
    private static final int BUTTON_OFFSET_X = 128;
    private static final int BUTTON_OFFSET_FROM_HALF_HEIGHT = -22;
    private static final int ANCHOR_PLAYER_SLOT_INDEX = 9;

    private static final WidgetSprites QUICK_STACK_SPRITES = new WidgetSprites(
        PocketStack.id("widget/quick_stack"),
        PocketStack.id("widget/quick_stack_disabled"),
        PocketStack.id("widget/quick_stack_highlighted")
    );
    private static final Identifier SLOT_PIN_SPRITE = PocketStack.id("widget/slot_pin");

    private PocketStackScreenHandler() {
    }

    public static void register(PocketStackClientController controller, KeyMapping quickStackKey) {
        Objects.requireNonNull(controller, "controller");

        ScreenEvents.AFTER_INIT.register((minecraft, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
                return;
            }

            if (containerScreen instanceof InventoryScreen inventoryScreen) {
                attachQuickStackButton(minecraft, inventoryScreen, controller);
            }

            registerSlotPinningAndDropGuard(minecraft, containerScreen, controller, quickStackKey);
        });
    }

    private static void attachQuickStackButton(
        Minecraft minecraft,
        InventoryScreen screen,
        PocketStackClientController controller
    ) {
        ImageButton button = new ImageButton(
            0,
            0,
            BUTTON_SIZE,
            BUTTON_SIZE,
            QUICK_STACK_SPRITES,
            pressed -> controller.requestQuickStack(minecraft),
            Component.translatable("gui.pocketstack.quick_stack.title")
        );
        button.setTooltip(Tooltip.create(Component.translatable("pocketstack.button.quick_stack.tooltip")));
        syncQuickStackButton(minecraft, screen, button, controller);
        Screens.getWidgets(screen).add(button);

        ScreenEvents.beforeExtract(screen).register(
            (targetScreen, graphics) -> syncQuickStackButton(minecraft, screen, button, controller)
        );
    }

    private static void syncQuickStackButton(
        Minecraft minecraft,
        InventoryScreen screen,
        ImageButton button,
        PocketStackClientController controller
    ) {
        if (!controller.canSendQuickStack(minecraft)) {
            button.setVisible(false);
            button.active = false;
            return;
        }

        Player player = minecraft.player;
        SlotWidget anchor = findAnchorInventorySlotWidget(screen, player);
        int leftPos;
        boolean showButton;

        if (anchor != null) {
            // SlotWidget's outer 18x18 frame is positioned at (leftPos + slot.x - 1, topPos + slot.y - 1)
            // and is updated by AbstractContainerScreen.updateScreenPositions() whenever Recipe Book toggles.
            leftPos = anchor.getX() + 1 - anchor.slot().x;
            showButton = anchor.isVisible();
        } else {
            leftPos = (screen.width - DEFAULT_INVENTORY_WIDTH) / 2;
            showButton = true;
        }

        button.setX(leftPos + BUTTON_OFFSET_X);
        button.setY(screen.height / 2 + BUTTON_OFFSET_FROM_HALF_HEIGHT);
        button.setVisible(showButton);
        // Keep button active during cooldown to avoid MC 26.4's red NOT_ALLOWED cursor;
        // PocketStackClientController quietly throttles repeat clicks.
        button.active = showButton;
    }

    private static void registerSlotPinningAndDropGuard(
        Minecraft minecraft,
        AbstractContainerScreen<?> screen,
        PocketStackClientController controller,
        KeyMapping quickStackKey
    ) {
        boolean[] suppressNextLeftRelease = new boolean[1];

        ScreenMouseEvents.allowMouseClick(screen).register((targetScreen, event) -> {
            if (event.button() != InputConstants.MOUSE_BUTTON_LEFT
                || !(event.hasAltDown() || minecraft.hasAltDown())) {
                return true;
            }
            Player player = minecraft.player;
            if (player == null) {
                return true;
            }

            SlotWidget clicked = findSlotWidgetAt(targetScreen, event.x(), event.y());
            if (clicked == null) {
                return true;
            }

            int containerSlot = resolvePinnablePlayerSlot(clicked.slot(), player);
            if (containerSlot < 0) {
                return true;
            }

            controller.togglePin(minecraft, containerSlot);
            suppressNextLeftRelease[0] = true;
            return false;
        });

        ScreenMouseEvents.allowMouseRelease(screen).register((targetScreen, event) -> {
            if (suppressNextLeftRelease[0] && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                suppressNextLeftRelease[0] = false;
                return false;
            }
            return true;
        });

        ScreenKeyboardEvents.allowKeyPress(screen).register((targetScreen, keyEvent) -> {
            Player player = minecraft.player;
            if (player == null) {
                return true;
            }

            // Covers both single-item drop (Q) and full-stack drop (Ctrl+Q)
            if (minecraft.options.keyDrop.matches(keyEvent)) {
                SlotWidget activeSlot = findHoveredOrFocusedSlotWidget(targetScreen);
                if (activeSlot != null) {
                    int containerSlot = resolvePinnablePlayerSlot(activeSlot.slot(), player);
                    if (containerSlot >= 0
                        && controller.shouldBlockContainerSlotDrop(minecraft, containerSlot, activeSlot.slot().getItem())) {
                        return false;
                    }
                }
            }

            if (targetScreen instanceof InventoryScreen inventoryScreen
                && !inventoryScreen.isInputCaptured()
                && quickStackKey != null
                && !quickStackKey.isUnbound()
                && quickStackKey.matches(keyEvent)) {
                controller.requestQuickStack(minecraft);
                // Drain click counter so ClientTickEvents.END_CLIENT_TICK never double-fires
                while (quickStackKey.consumeClick()) {
                    // drained intentionally
                }
                return false;
            }

            return true;
        });
    }

    public static void renderSlotPinOverlay(
        Minecraft minecraft,
        Slot slot,
        GuiGraphicsExtractor graphics,
        int slotInnerX,
        int slotInnerY
    ) {
        PocketStackClientController controller = PocketStackClient.getController();
        if (controller == null || minecraft == null || minecraft.player == null || graphics == null) {
            return;
        }
        int containerSlot = resolvePinnablePlayerSlot(slot, minecraft.player);
        if (containerSlot >= 0 && controller.isSlotPinned(containerSlot)) {
            graphics.blitSprite(
                GuiPipeline.TEXTURED,
                SLOT_PIN_SPRITE,
                slotInnerX,
                slotInnerY,
                16,
                16
            );
        }
    }

    private static int resolvePinnablePlayerSlot(Slot slot, Player player) {
        if (slot == null || player == null || slot.container != player.getInventory()) {
            return -1;
        }
        int containerSlot = slot.getContainerSlot();
        return PinnedSlotsStore.isValidSlotIndex(containerSlot) ? containerSlot : -1;
    }

    private static SlotWidget findAnchorInventorySlotWidget(Screen screen, Player player) {
        if (player == null) {
            return null;
        }
        SlotWidget[] found = new SlotWidget[1];
        forEachSlotWidget(screen, slotWidget -> {
            if (found[0] != null) {
                return;
            }
            Slot slot = slotWidget.slot();
            if (slot != null
                && slot.container == player.getInventory()
                && slot.getContainerSlot() == ANCHOR_PLAYER_SLOT_INDEX) {
                found[0] = slotWidget;
            }
        });
        return found[0];
    }

    private static SlotWidget findSlotWidgetAt(Screen screen, double mouseX, double mouseY) {
        SlotWidget[] found = new SlotWidget[1];
        forEachSlotWidget(screen, slotWidget -> {
            if (found[0] == null && isPointInsideSlotWidget(slotWidget, mouseX, mouseY)) {
                found[0] = slotWidget;
            }
        });
        return found[0];
    }

    private static boolean isPointInsideSlotWidget(SlotWidget slotWidget, double mouseX, double mouseY) {
        // Explicit geometric hit-test instead of AbstractWidget.isMouseOver, which in MC 26.4 also checks
        // Minecraft.getLastInputType().isMouse() and would return false right after pressing E or Alt.
        return slotWidget.isVisible()
            && slotWidget.isActive()
            && mouseX >= slotWidget.getX()
            && mouseX < slotWidget.getX() + slotWidget.getWidth()
            && mouseY >= slotWidget.getY()
            && mouseY < slotWidget.getY() + slotWidget.getHeight();
    }

    private static SlotWidget findHoveredOrFocusedSlotWidget(Screen screen) {
        SlotWidget[] hovered = new SlotWidget[1];
        SlotWidget[] focused = new SlotWidget[1];
        forEachSlotWidget(screen, slotWidget -> {
            if (!slotWidget.isVisible() || !slotWidget.isActive()) {
                return;
            }
            if (hovered[0] == null && slotWidget.isHovered()) {
                hovered[0] = slotWidget;
            } else if (focused[0] == null && slotWidget.isFocused()) {
                focused[0] = slotWidget;
            }
        });
        return hovered[0] != null ? hovered[0] : focused[0];
    }

    private static void forEachSlotWidget(Screen screen, Consumer<SlotWidget> consumer) {
        // AbstractContainerScreen adds SlotGroups via Screen.addWidget (into screen.children()),
        // NOT addRenderableWidget (Screens.getWidgets only sees Screen.renderables).
        // Traverse ContainerEventHandler.children() recursively to reach every nested SlotWidget.
        collectSlotWidgets(screen, consumer);
    }

    private static void collectSlotWidgets(ContainerEventHandler container, Consumer<SlotWidget> consumer) {
        for (GuiEventListener child : container.children()) {
            if (child instanceof SlotWidget slotWidget) {
                consumer.accept(slotWidget);
            } else if (child instanceof ContainerEventHandler nestedContainer) {
                collectSlotWidgets(nestedContainer, consumer);
            }
        }
    }
}
