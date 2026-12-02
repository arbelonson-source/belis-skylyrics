package dev.beli.skylyrics.mixin;

import java.util.BitSet;
//? if <1.21.4 {
/*import net.minecraft.client.gui.components.toasts.ToastComponent;
*///?} else {
import net.minecraft.client.gui.components.toasts.ToastManager;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Which of the toast column's slots (recipe, advancement and tutorial pop-ups, 32 high each, top right) are taken, so the
 * Record card can step under them. The set has this name on every supported version; the class was ToastComponent until 1.21.4.
 */
//? if <1.21.4 {
/*@Mixin(ToastComponent.class)
*///?} else {
@Mixin(ToastManager.class)
//?}
public interface ToastsAccessor {
	@Accessor("occupiedSlots")
	BitSet skylyrics$getOccupiedSlots();

	//? if >=1.21.8 {
	/** The "Now Playing" music toast's holder (its type is package-private); null while no music toast is up. 1.21.8 and later. */
	@Accessor("nowPlayingToast")
	Object skylyrics$getNowPlayingToast();
	//?}
}
