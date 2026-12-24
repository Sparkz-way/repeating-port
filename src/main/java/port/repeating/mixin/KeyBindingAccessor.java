package port.repeating.mixin;

import net.minecraft.client.option.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads and writes the number of unprocessed clicks on a key. */
@Mixin(KeyBinding.class)
public interface KeyBindingAccessor {
    @Accessor("timesPressed")
    int repeating$getTimesPressed();

    @Accessor("timesPressed")
    void repeating$setTimesPressed(int times);
}
