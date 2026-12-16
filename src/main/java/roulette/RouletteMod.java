package roulette;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.util.StringUtils;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Erstatter case-menuerne ("Opening ...") med et roulette-hjul.
 * Alle andre kister lader vi være i fred.
 */
@Mod(modid = "rouletteanim", name = "RouletteAnim", version = "1.0",
        clientSideOnly = true, acceptedMinecraftVersions = "[1.8.9]")
public class RouletteMod {

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        if (!(event.gui instanceof GuiChest) || event.gui instanceof RouletteGui) return;

        GuiChest chest = (GuiChest) event.gui;
        if (!(chest.inventorySlots instanceof ContainerChest)) return;

        IInventory lower = ((ContainerChest) chest.inventorySlots).getLowerChestInventory();
        String title = StringUtils.stripControlCodes(lower.getDisplayName().getUnformattedText());

        // Case-menuen hedder fx "Opening adiamond"
        if (title.toLowerCase().startsWith("opening")) {
            event.gui = new RouletteGui(Minecraft.getMinecraft().thePlayer.inventory, lower, title);
        }
    }
}
