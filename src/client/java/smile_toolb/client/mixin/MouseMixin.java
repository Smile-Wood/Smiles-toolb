package smile_toolb.client.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smile_toolb.client.compat.InputEvents;

/**
 * 把鼠标按键转成固定回调。
 *
 * <p>本模组锁定 Minecraft 1.21.1，注入点按该版本的
 * {@code MouseHandler#onPress(long, int, int, int)} 写死。</p>
 */
@Mixin(MouseHandler.class)
public abstract class MouseMixin {

	@Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
	private void toolb$mouseButton(long window, int button, int action, int modifiers,
			CallbackInfo ci) {
		if (InputEvents.dispatchMouseButton(window, button, action)) {
			ci.cancel();
		}
	}
}
