package games.alejandrocoria.mapfrontiers.client.gui.component.button;

import games.alejandrocoria.mapfrontiers.client.gui.ColorConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import javax.annotation.ParametersAreNonnullByDefault;

@ParametersAreNonnullByDefault
public final class BannerLinkButton extends ButtonBase {
    private static final int FOCUS_BORDER_PIXELS = 1;

    private final Identifier texture;
    private final int textureWidth;
    private final int textureHeight;
    private float pixelsToGui = 1.f;

    public BannerLinkButton(Identifier texture, int textureWidth, int textureHeight, Component narration, OnPress onPress) {
        super(0, 0, textureWidth + 2 * FOCUS_BORDER_PIXELS, textureHeight + 2 * FOCUS_BORDER_PIXELS,
                narration, onPress, Button.DEFAULT_NARRATION);
        this.texture = texture;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    public void setScaleFactor(float scaleFactor) {
        pixelsToGui = scaleFactor / Minecraft.getInstance().getWindow().getGuiScale();
        setWidth((int) Math.ceil((textureWidth + 2 * FOCUS_BORDER_PIXELS) * pixelsToGui));
        setHeight((int) Math.ceil((textureHeight + 2 * FOCUS_BORDER_PIXELS) * pixelsToGui));
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX(), getY());
        graphics.pose().scale(pixelsToGui, pixelsToGui);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, FOCUS_BORDER_PIXELS, FOCUS_BORDER_PIXELS, 0, 0,
                textureWidth, textureHeight, textureWidth, textureHeight);
        if (isKeyboardFocused()) {
            graphics.outline(0, 0, textureWidth + 2 * FOCUS_BORDER_PIXELS,
                    textureHeight + 2 * FOCUS_BORDER_PIXELS, ColorConstants.WHITE);
        }
        graphics.pose().popMatrix();
    }
}
