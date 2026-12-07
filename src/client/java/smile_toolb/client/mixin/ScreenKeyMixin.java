package smile_toolb.client.mixin;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import smile_toolb.client.compat.InputEvents;

/**
 * 把界面按键转成固定回调。
 *
 * <p>本模组锁定 Minecraft 1.21.1，因此注入点直接按该版本的
 * {@code Screen#keyPressed(int, int, int)} 签名写死 —— 不需要跨版本的条件编译，
 * 也不需要 refmap 里的多套描述符。</p>
 */
@Mixin(Screen.class)
public abstract class ScreenKeyMixin {

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void toolb$screenKey(int keyCode, int scanCode, int modifiers,
			CallbackInfoReturnable<Boolean> cir) {
		if (InputEvents.dispatchScreenKey(this, keyCode, scanCode, modifiers)) {
			cir.setReturnValue(true);
		}
	}
}
