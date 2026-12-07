package smile_toolb.client.mixin;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smile_libbox.api.ui.Ui;
import smile_toolb.client.compat.ChatDraftEvents;

/**
 * 聊天框草稿的注入点。
 *
 * <p>输入框是 {@code EditBox}（MC 类型），这类注入没法用纯 Java 表达，
 * 所以由本模组自己按目标版本编译；使用方通过 {@link ChatDraftEvents}
 * 注册纯 Java 回调，不必认识任何 MC 类。</p>
 *
 * <p>三个注入点：{@code ChatScreen#init}（回填草稿）、{@code #onClose} 与
 * {@code #removed}（落盘草稿）。{@code removed()} 由 {@code Minecraft#setScreen}
 * 在界面被换掉时调用，因此关闭聊天框、断开服务器、被顶号三种情况都会落盘。</p>
 *
 * <p><b>发送与关闭必须区分开</b>：原版 {@code handleChatInput} 只发包、<b>不清空</b>
 * {@code EditBox}，随后 {@code keyPressed} 才 {@code setScreen(null)}。若直接按
 * {@code removed()} 里的输入框内容落盘，刚发出去的那条消息会被当成草稿存下来。
 * 所以这里统一用「提交时记下文本，关闭时发现没变就不存」这一招。</p>
 */
@Mixin(ChatScreen.class)
public abstract class ChatDraftMixin {

	@Shadow
	protected EditBox input;

	/** 已提交（真正发出去）的原文，用来在关闭时识别「关闭前那一下是发送」。 */
	@Unique
	private String toolb$submittedText;

	/**
	 * 这一次打开已经落过盘。
	 *
	 * <p>1.21.x 起 {@code ChatScreen#onClose} 会先处理自己的会话内草稿，可能在
	 * {@code removed()} 之前就把输入框清空；只在 {@code removed()} 里读文本会读到空串。
	 * 因此先在 {@code onClose} 的 HEAD 抓（那时文本还在），{@code removed} 只作兜底。</p>
	 */
	@Unique
	private boolean toolb$captured;

	@Inject(method = "init()V", at = @At("TAIL"), require = 1)
	private void toolb$restoreChatDraft(CallbackInfo ci) {
		this.toolb$captured = false;
		if (this.input == null || !this.input.getValue().isEmpty()) {
			// 原版已经有 initial / 草稿 / 命令预填时不动它
			return;
		}
		String draft = ChatDraftEvents.dispatchRestore(Ui.serverAddress());
		if (draft != null && !draft.isEmpty()) {
			this.input.setValue(draft);
		}
	}

	/** 关闭的第一现场：此时输入框里还是玩家写的原文。 */
	@Inject(method = "onClose()V", at = @At("HEAD"), require = 0)
	private void toolb$captureOnClose(CallbackInfo ci) {
		toolb$captureOnce();
	}

	@Inject(method = "removed()V", at = @At("HEAD"), require = 1)
	private void toolb$captureChatDraft(CallbackInfo ci) {
		toolb$captureOnce();
	}

	/** 一次打开只落一次盘：{@code onClose} 抓过之后 {@code removed} 不再插手。 */
	@Unique
	private void toolb$captureOnce() {
		if (this.toolb$captured || this.input == null) {
			return;
		}
		this.toolb$captured = true;
		String value = this.input.getValue();
		if (this.toolb$submittedText != null && this.toolb$submittedText.equals(value)) {
			// 这一轮是「发送后关掉」：输入框里留着的正是刚发出去的文本，不是草稿
			this.toolb$submittedText = null;
			ChatDraftEvents.dispatchCapture(Ui.serverAddress(), "");
			return;
		}
		ChatDraftEvents.dispatchCapture(Ui.serverAddress(), value);
	}

	/**
	 * 提交消息时先把该地址的草稿作废，并记下原文供 {@link #toolb$captureChatDraft} 判重。
	 *
	 * <p>只认「参数与输入框内容一致」的提交：别的 mod 代发命令（宏、快捷键）时输入框里可能
	 * 还有玩家自己没写完的草稿，那不该被清掉。</p>
	 */
	@Unique
	private void toolb$onInputHandled(String text) {
		if (this.input == null || text == null || text.isEmpty()) {
			return;
		}
		if (!this.input.getValue().equals(text)) {
			return;
		}
		this.toolb$submittedText = text;
		ChatDraftEvents.dispatchCapture(Ui.serverAddress(), "");
	}

	@Inject(method = "handleChatInput(Ljava/lang/String;Z)V", at = @At("HEAD"), require = 0)
	private void toolb$clearChatDraft(String text, boolean addToHistory, CallbackInfo ci) {
		this.toolb$onInputHandled(text);
	}
}
