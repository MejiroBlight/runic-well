package mejiroblight.runicwell.well

import com.mojang.serialization.Codec
import com.mojang.serialization.DataResult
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

data class WellIngredient(val ingredient: Ingredient, val count: Int) {
    companion object {
        val CODEC: Codec<WellIngredient> = RecordCodecBuilder.create { instance ->
            instance.group(
                Ingredient.CODEC_NONEMPTY.fieldOf("ingredient").forGetter(WellIngredient::ingredient),
                Codec.intRange(1, 64).fieldOf("count").forGetter(WellIngredient::count)
            ).apply(instance, ::WellIngredient)
        }
    }
}

class WellRecipe(val inputs: List<WellIngredient>, val result: ItemStack, val time: Int) : Recipe<RecipeInput> {
    override fun matches(input: RecipeInput, level: Level): Boolean =
        input.size() >= inputs.size && inputs.indices.all { i ->
            val stack = input.getItem(i)
            inputs[i].ingredient.test(stack) && stack.count >= inputs[i].count
        }

    override fun assemble(input: RecipeInput, registries: HolderLookup.Provider): ItemStack = result.copy()
    override fun canCraftInDimensions(width: Int, height: Int): Boolean = width * height >= inputs.size
    override fun getResultItem(registries: HolderLookup.Provider): ItemStack = result
    override fun getIngredients(): NonNullList<Ingredient> = NonNullList.create<Ingredient>().apply {
        inputs.forEach { add(it.ingredient) }
    }
    override fun getSerializer(): RecipeSerializer<*> = RunicWell.WELL_RECIPE_SERIALIZER.get()
    override fun getType(): RecipeType<*> = RunicWell.WELL_RECIPE_TYPE.get()

    object Serializer : RecipeSerializer<WellRecipe> {
        private val inputsCodec = WellIngredient.CODEC.listOf().validate {
            if (it.size in 1..4) DataResult.success(it)
            else DataResult.error { "Well recipes require between one and four ingredients" }
        }
        private val codec: MapCodec<WellRecipe> = RecordCodecBuilder.mapCodec { instance ->
            instance.group(
                inputsCodec.fieldOf("ingredients").forGetter(WellRecipe::inputs),
                ItemStack.STRICT_CODEC.fieldOf("result").forGetter(WellRecipe::result),
                Codec.intRange(1, Int.MAX_VALUE).fieldOf("time").forGetter(WellRecipe::time)
            ).apply(instance, ::WellRecipe)
        }
        private val stream: StreamCodec<RegistryFriendlyByteBuf, WellRecipe> = object : StreamCodec<RegistryFriendlyByteBuf, WellRecipe> {
            override fun encode(buffer: RegistryFriendlyByteBuf, value: WellRecipe) {
                buffer.writeVarInt(value.inputs.size)
                value.inputs.forEach {
                    Ingredient.CONTENTS_STREAM_CODEC.encode(buffer, it.ingredient)
                    buffer.writeVarInt(it.count)
                }
                ItemStack.STREAM_CODEC.encode(buffer, value.result)
                buffer.writeVarInt(value.time)
            }

            override fun decode(buffer: RegistryFriendlyByteBuf): WellRecipe {
                val count = buffer.readVarInt()
                require(count in 1..4) { "Invalid well recipe ingredient count: $count" }
                val inputs = List(count) {
                    val ingredient = Ingredient.CONTENTS_STREAM_CODEC.decode(buffer)
                    val amount = buffer.readVarInt()
                    require(amount in 1..64) { "Invalid well ingredient amount: $amount" }
                    WellIngredient(ingredient, amount)
                }
                val result = ItemStack.STREAM_CODEC.decode(buffer)
                val time = buffer.readVarInt()
                require(!result.isEmpty && time > 0) { "Invalid well recipe result or time" }
                return WellRecipe(inputs, result, time)
            }
        }
        override fun codec(): MapCodec<WellRecipe> = codec
        override fun streamCodec(): StreamCodec<RegistryFriendlyByteBuf, WellRecipe> = stream
    }
}
