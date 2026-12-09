package mejiroblight.runicwell.well

import mejiroblight.mejiro_core.ui.Display
import mejiroblight.mejiro_core.ui.FlexDirection
import mejiroblight.mejiro_core.ui.Overflow
import mejiroblight.mejiro_core.ui.UiComponents
import mejiroblight.runicwell.RunicWell
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.neoforged.neoforge.gametest.GameTestHolder
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate

@GameTestHolder(RunicWell.MODID)
@PrefixGameTestTemplate(false)
class UiFlexLayoutGameTests {
    companion object {
        @JvmStatic
        @GameTest(templateNamespace = "minecraft", template = "bastion/mobs/empty")
        fun paddedFlexStretch(helper: GameTestHelper) {
            val ui = UiComponents()
            val left = ui.div({ it.width(100).height(30).padding(2) })
            val right = ui.div({ it.width(186).height(30).padding(3) })
            val row = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).gap(6) }, left, right
            )
            val root = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).padding(5) }, row
            )
            root.layoutAllocated(0, 0, 300, 190)
            check(row.bounds().x() == 5 && row.bounds().width() == 290)
            check(right.bounds().x() + right.bounds().width() <= 295)

            val tall = ui.div({ it.width(20).height(200) })
            val column = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN) }, tall
            )
            val horizontalRoot = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.ROW).padding(5) }, column
            )
            horizontalRoot.layoutAllocated(0, 0, 100, 100)
            check(column.bounds().y() == 5 && column.bounds().height() == 90)
            check(tall.bounds().y() + tall.bounds().height() <= 95)

            val fixed = ui.div({ it.width(400).height(20) })
            val scroll = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).overflowX(Overflow.SCROLLABLE) },
                fixed
            )
            scroll.layoutAllocated(0, 0, 300, 100)
            scroll.scrollTo(1000, 0)
            check(scroll.scrollOffsetX() == 100)

            val wideContent = ui.div({ it.width(400).height(20) })
            val stretched = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.ROW) }, wideContent
            )
            val autoScroll = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).overflowX(Overflow.SCROLLABLE) },
                stretched
            )
            autoScroll.layoutAllocated(0, 0, 300, 100)
            autoScroll.scrollTo(1000, 0)
            check(stretched.bounds().width() == 300 && autoScroll.scrollOffsetX() == 0)

            val minimum = ui.div({ it.minWidth(350).height(20) })
            val minScroll = ui.div(
                { it.display(Display.FLEX).flexDirection(FlexDirection.COLUMN).overflowX(Overflow.SCROLLABLE) },
                minimum
            )
            minScroll.layoutAllocated(0, 0, 300, 100)
            minScroll.scrollTo(1000, 0)
            check(minimum.bounds().width() == 350 && minScroll.scrollOffsetX() == 50)
            helper.succeed()
        }
    }
}
