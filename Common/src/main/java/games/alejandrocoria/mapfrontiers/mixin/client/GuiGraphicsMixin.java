package games.alejandrocoria.mapfrontiers.mixin.client;

import games.alejandrocoria.mapfrontiers.client.gui.GuiGraphicsMouseScale;
import games.alejandrocoria.mapfrontiers.client.gui.screen.AutoScaledScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GuiGraphicsExtractor.class)
public class GuiGraphicsMixin implements GuiGraphicsMouseScale {
    @Unique
    private float mapfrontiers$mouseScale = 1.f;

    @Override
    public float mapfrontiers$setMouseScale(float scale) {
        float previousScale = mapfrontiers$mouseScale;
        mapfrontiers$mouseScale = scale;
        return previousScale;
    }

    @Inject(method = {"mouseX", "mouseY"}, at = @At("RETURN"), cancellable = true)
    private void mapfrontiers$scaleMouseCoordinate(CallbackInfoReturnable<Integer> callback) {
        int coordinate = callback.getReturnValueI();
        // extractWithoutMouse uses -1 for both coordinates.
        if (mapfrontiers$mouseScale != 1.f && coordinate != -1) {
            callback.setReturnValue((int) (coordinate * mapfrontiers$mouseScale));
        }
    }

    @ModifyArg(method = "containsPointInScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor$ScissorStack;containsPoint(II)Z"), index = 0)
    private int mapfrontiers$scaleScissorX(int x) {
        return mapfrontiers$scaleScissorCoordinate(x);
    }

    @ModifyArg(method = "containsPointInScissor", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor$ScissorStack;containsPoint(II)Z"), index = 1)
    private int mapfrontiers$scaleScissorY(int y) {
        return mapfrontiers$scaleScissorCoordinate(y);
    }

    private static int mapfrontiers$scaleScissorCoordinate(int coordinate) {
        Screen screen = Minecraft.getInstance().gui.screen();
        if (screen instanceof AutoScaledScreen autoScaledScreen && autoScaledScreen.getScaleFactor() != 1.f) {
            return (int) Math.floor(coordinate / autoScaledScreen.getScaleFactor());
        }

        return coordinate;
    }
}
