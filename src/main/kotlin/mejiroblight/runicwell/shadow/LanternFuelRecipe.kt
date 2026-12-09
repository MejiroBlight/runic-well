package mejiroblight.runicwell.shadow

import com.mojang.serialization.Codec
import com.mojang.serialization.MapCodec
import com.mojang.serialization.codecs.RecordCodecBuilder
import mejiroblight.runicwell.RunicWell
import net.minecraft.core.HolderLookup
import net.minecraft.core.NonNullList
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.Recipe
import net.minecraft.world.item.crafting.RecipeInput
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level

class LanternFuelRecipe(val ingredient: Ingredient, val amount: Int) : Recipe<RecipeInput> {
    override fun matches(input: RecipeInput, level: Level): Boolean =
        input.size() > 0 && ingredient.test(input.getItem(0))

    override fun assemble(input: RecipeInput, registries: HolderLookup.Provider): ItemStack = ItemStack.EMPTY
    override fun canCraftInDimensions(width: Int, height: Int): Boolean = width * height > 0
    override fun getResultItem(registries: HolderLookup.Provider): ItemStack = ItemStack.EMPTY
    override fun getIngredients(): NonNullList<Ingredient> = NonNullList.of(Ingredient.EMPTY, ingredient)
    override fun getSerializer(): RecipeSerializer<*> = RunicWell.LANTERN_FUEL_SERIALIZER.get()
    override fun getType(): RecipeType<*> = RunicWell.LANTERN_FUEL_TYPE.get()

    object Serializer : RecipeSerializer<LanternFuelRecipe> {
        private val codec: MapCodec<LanternFuelRecipe> = RecordCodecBuilder.mapCodec { instance ->
            instance.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(LanternFuelRecipe::ingredient),
                Codec.intRange(1, ShadowBanishingLanternItem.MAX_LIGHT)
                    .fieldOf("amount").forGetter(LanternFuelRecipe::amount)
            ).apply(instance, ::LanternFuelRecipe)
        }
        private val stream: StreamCodec<RegistryFriendlyByteBuf, LanternFuelRecipe> =
            object : StreamCodec<RegistryFriendlyByteBuf, LanternFuelRecipe> {
                override fun encode(buffer: RegistryFriendlyByteBuf, recipe: LanternFuelRecipe) {
                    Ingredient.CONTENTS_STREAM_CODEC.encode(buffer, recipe.ingredient)
                    buffer.writeVarInt(recipe.amount)
                }

                override fun decode(buffer: RegistryFriendlyByteBuf): LanternFuelRecipe {
                    val ingredient = Ingredient.CONTENTS_STREAM_CODEC.decode(buffer)
                    val amount = buffer.readVarInt()
                    require(amount in 1..ShadowBanishingLanternItem.MAX_LIGHT) {
                        "Invalid lantern fuel amount: $amount"
                    }
                    return LanternFuelRecipe(ingredient, amount)
                }
            }

        override fun codec(): MapCodec<LanternFuelRecipe> = codec
        override fun streamCodec(): StreamCodec<RegistryFriendlyByteBuf, LanternFuelRecipe> = stream
    }
}
