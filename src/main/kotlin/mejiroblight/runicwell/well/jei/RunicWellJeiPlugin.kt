package mejiroblight.runicwell.well.jei

import mejiroblight.runicwell.RunicWell
import mejiroblight.runicwell.well.WellRecipe
import mezz.jei.api.IModPlugin
import mezz.jei.api.JeiPlugin
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.RecipeType as JeiRecipeType
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.registration.IRecipeCategoryRegistration
import mezz.jei.api.registration.IRecipeRegistration
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items

@JeiPlugin
class RunicWellJeiPlugin : IModPlugin {
    override fun getPluginUid(): ResourceLocation =
        ResourceLocation.fromNamespaceAndPath(RunicWell.MODID, "jei_plugin")

    override fun registerCategories(registration: IRecipeCategoryRegistration) {
        registration.addRecipeCategories(WellRecipeCategory(registration.jeiHelpers.guiHelper))
    }

    override fun registerRecipes(registration: IRecipeRegistration) {
        val recipes = Minecraft.getInstance().level?.recipeManager
            ?.getAllRecipesFor(RunicWell.WELL_RECIPE_TYPE.get())
            ?.map { it.value }
            .orEmpty()
        registration.addRecipes(WellRecipeCategory.TYPE, recipes)
    }
}

private class WellRecipeCategory(guiHelper: IGuiHelper) : IRecipeCategory<WellRecipe> {
    private val background = guiHelper.createBlankDrawable(150, 70)
    private val icon = guiHelper.createDrawableItemStack(Items.BARREL.defaultInstance)
    private val arrow = guiHelper.recipeArrow

    override fun getRecipeType(): JeiRecipeType<WellRecipe> = TYPE
    override fun getTitle(): Component = Component.translatable("jei.runicwell.category")
    override fun getBackground(): IDrawable = background
    override fun getIcon(): IDrawable = icon

    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: WellRecipe, focuses: IFocusGroup) {
        recipe.inputs.forEachIndexed { index, ingredient ->
            builder.addInputSlot(index * 24, 8)
                .setStandardSlotBackground()
                .addItemStacks(ingredient.ingredient.items.map { it.copyWithCount(ingredient.count) })
        }
        builder.addOutputSlot(124, 8)
            .setOutputSlotBackground()
            .addItemStack(recipe.result)
    }

    override fun draw(
        recipe: WellRecipe,
        recipeSlotsView: mezz.jei.api.gui.ingredient.IRecipeSlotsView,
        graphics: GuiGraphics,
        mouseX: Double,
        mouseY: Double
    ) {
        arrow.draw(graphics, 91, 8)
        graphics.drawString(
            Minecraft.getInstance().font,
            Component.translatable("jei.runicwell.processing_time", recipe.time / 20.0),
            4,
            47,
            0x404040,
            false
        )
    }

    companion object {
        val TYPE: JeiRecipeType<WellRecipe> =
            JeiRecipeType.create(RunicWell.MODID, "well", WellRecipe::class.java)
    }
}
