package com.modhub.mixin;

import com.modhub.gui.ModHubScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
    protected GameMenuScreenMixin(Text title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void modhub$addModsStoreButton(CallbackInfo ci) {
        int buttonWidth = 82;
        int buttonHeight = 20;
        int x = this.width - buttonWidth - 6;
        int y = 6;
        this.addButton(new ButtonWidget(
                x,
                y,
                buttonWidth,
                buttonHeight,
                new TranslatableText("gui.modhub.button.store"),
                button -> {
                    if (this.client != null) {
                        this.client.openScreen(new ModHubScreen(this));
                    }
                }
        ));
    }
}
