package roulette;

import net.minecraft.block.Block;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vi arver GuiChest, så serverens menu stadig er "åben" i baggrunden
 * (items opdateres, Esc lukker osv.), men vi tegner et hjul i stedet.
 */
public class RouletteGui extends GuiChest {

    private static final int SEGMENTS = 12;
    private static final float STEP = 360f / SEGMENTS;

    private final IInventory lower;
    private final String caseName;

    private final ItemStack[] segs = new ItemStack[SEGMENTS];
    private final List<ItemStack> prizes = new ArrayList<ItemStack>();
    private final Set<String> seen = new HashSet<String>();

    private String lastSig = "";
    private boolean started = false;
    private boolean finished = false;
    private int changes = 0;
    private int idleTicks = 0;

    private float angle = 0f, prevAngle = 0f, target = 0f;
    private ItemStack winner = null;
    private int finishedTicks = 0;

    public RouletteGui(IInventory playerInv, IInventory lower, String title) {
        super(playerInv, lower);
        this.lower = lower;
        String rest = title.replaceFirst("(?i)^opening\\s*", "").trim();
        // "adiamond" -> "diamond"
        if (rest.length() > 1 && rest.charAt(0) == 'a' && rest.indexOf(' ') < 0) rest = rest.substring(1);
        this.caseName = rest.toUpperCase();
    }

    // ---------------------------------------------------------------- logik

    private boolean isFiller(ItemStack s) {
        if (s == null) return true;
        Item it = s.getItem();
        Block[] fillers = {Blocks.stained_glass_pane, Blocks.glass_pane, Blocks.stained_glass,
                Blocks.glass, Blocks.redstone_torch, Blocks.torch};
        for (Block b : fillers) if (it == Item.getItemFromBlock(b)) return true;
        return false;
    }

    private String key(ItemStack s) {
        return Item.getIdFromItem(s.getItem()) + ":" + s.getMetadata() + ":" + s.getDisplayName();
    }

    private void collectPrizes() {
        int n = lower.getSizeInventory();
        for (int i = 0; i < n; i++) {
            ItemStack s = lower.getStackInSlot(i);
            if (!isFiller(s) && seen.add(key(s))) {
                ItemStack c = s.copy();
                c.stackSize = 1;
                prizes.add(c);
            }
        }
        if (!prizes.isEmpty()) {
            for (int i = 0; i < SEGMENTS; i++) segs[i] = prizes.get(i % prizes.size());
        }
    }

    @Override
    public void updateScreen() {
        super.updateScreen();

        int n = lower.getSizeInventory();
        StringBuilder sb = new StringBuilder();
        boolean hasItems = false;
        for (int i = 0; i < n; i++) {
            ItemStack s = lower.getStackInSlot(i);
            if (s == null) sb.append('-');
            else { hasItems = true; sb.append(Item.getIdFromItem(s.getItem())).append(':').append(s.getMetadata()); }
            sb.append(',');
        }
        String sig = sb.toString();

        if (!started) {
            if (hasItems) { started = true; lastSig = sig; collectPrizes(); }
        } else if (!sig.equals(lastSig)) {
            lastSig = sig;
            idleTicks = 0;
            changes++;
            if (!finished) target += STEP; // ét skridt pr. skift hos serveren
        } else {
            idleTicks++;
        }

        // Færdig når serveren har holdt pause en tid efter en række skift
        if (started && !finished && changes >= 6 && idleTicks >= 20) finish(n);

        prevAngle = angle;
        angle += (target - angle) * 0.35f;
        if (finished) finishedTicks++;
    }

    private void finish(int n) {
        finished = true;
        ItemStack w = lower.getStackInSlot(n / 2); // midterste felt = vinderen
        if (isFiller(w)) {
            w = null;
            for (int i = 9; i < Math.min(18, n) && w == null; i++) {
                ItemStack s = lower.getStackInSlot(i);
                if (!isFiller(s)) w = s;
            }
        }
        if (w == null) return;
        winner = w.copy();
        winner.stackSize = 1;

        // find det segment (fremad fra nu) der indeholder vinderen
        int best = -1;
        float bestDelta = 1e9f;
        for (int i = 0; i < SEGMENTS; i++) {
            if (segs[i] != null && key(segs[i]).equals(key(winner))) {
                float d = deltaTo(i);
                if (d < bestDelta) { bestDelta = d; best = i; }
            }
        }
        if (best < 0) { // vinderen var ikke på hjulet endnu: læg den ind på nærmeste felt
            best = 0;
            for (int i = 0; i < SEGMENTS; i++) if (deltaTo(i) < deltaTo(best)) best = i;
            segs[best] = winner;
        }
        target += deltaTo(best);
    }

    /** Hvor mange grader hjulet skal dreje fra target for at segment i står under markøren (toppen). */
    private float deltaTo(int i) {
        float wanted = 270f - (i + 0.5f) * STEP;
        float d = (wanted - target) % 360f;
        if (d < 0) d += 360f;
        return d;
    }

    // ------------------------------------------------------------- tegning

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        int cx = width / 2;
        int cy = height / 2 + 6;
        float R = Math.min(height * 0.34f, width * 0.30f);
        float a = prevAngle + (angle - prevAngle) * partialTicks;

        drawCenteredString(fontRendererObj, "\u00a7l" + caseName + " CASE", cx, (int) (cy - R - 34), 0xFFFFFF);

        drawWheel(cx, cy, R, a);

        if (finished && winner != null && finishedTicks > 4) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(cx, cy + R + 16, 0);
            GlStateManager.scale(2f, 2f, 1f);
            drawCenteredString(fontRendererObj, "\u00a7l\u00a76DU VANDT", 0, 0, 0xFFAA00);
            GlStateManager.popMatrix();
            drawCenteredString(fontRendererObj, winner.getDisplayName(), cx, (int) (cy + R + 36), 0xFFFFFF);
        }
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private void drawWheel(int cx, int cy, float R, float angleDeg) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0);

        // kant (træ + guld)
        disc(R * 1.10f, 0xFF3E1A10);
        disc(R * 1.06f, 0xFF6E3320);
        disc(R * 1.00f, 0xFFF0C83C);

        GlStateManager.rotate(angleDeg, 0, 0, 1);

        // felter (små mellemrum viser guld-skillelinjer)
        for (int i = 0; i < SEGMENTS; i++) {
            float a0 = i * STEP + 0.8f, a1 = (i + 1) * STEP - 0.8f;
            int col = (i % 2 == 0) ? 0xFFB02830 : 0xFF16161C;
            sector(R * 0.36f, R * 0.96f, a0, a1, col);
        }
        // grøn filt + guld-nav + eger
        disc(R * 0.36f, 0xFFF0C83C);
        disc(R * 0.34f, 0xFF185C34);
        disc(R * 0.18f, 0xFFF0C83C);
        disc(R * 0.14f, 0xFFFFE680);
        for (int k = 0; k < 4; k++) {
            float s = k * 90f;
            sector(R * 0.14f, R * 0.34f, s + 44f, s + 46f, 0xFFF0C83C);
        }

        // items på felterne
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableRescaleNormal();
        float size = R * 0.24f / 16f;
        float rr = R * 0.66f;
        for (int i = 0; i < SEGMENTS; i++) {
            if (segs[i] == null) continue;
            double ang = Math.toRadians((i + 0.5f) * STEP);
            GlStateManager.pushMatrix();
            GlStateManager.translate((float) (Math.cos(ang) * rr), (float) (Math.sin(ang) * rr), 0);
            GlStateManager.rotate((i + 0.5f) * STEP + 90f, 0, 0, 1);
            GlStateManager.scale(size * 1.6f, size * 1.6f, 1f);
            mc.getRenderItem().renderItemIntoGUI(segs[i], -8, -8);
            GlStateManager.popMatrix();
        }
        GlStateManager.disableRescaleNormal();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();

        // markør i toppen (gul trekant)
        triangle(cx - 9, cy - R - 14, cx + 9, cy - R - 14, cx, cy - R + 8, 0xFF2A1A00);
        triangle(cx - 7, cy - R - 12, cx + 7, cy - R - 12, cx, cy - R + 5, 0xFFFFC000);
    }

    // ---------------------------------------------------- små tegne-hjælpere

    private static void begin(int mode, WorldRenderer wr) {
        wr.begin(mode, DefaultVertexFormats.POSITION_COLOR);
    }

    private static void prep() {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
    }

    private static void done() {
        GlStateManager.enableTexture2D();
        GlStateManager.color(1f, 1f, 1f, 1f);
    }

    private static void vertex(WorldRenderer wr, double x, double y, int argb) {
        wr.pos(x, y, 0).color((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, (argb >>> 24) & 255).endVertex();
    }

    private void disc(float r, int argb) {
        prep();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        begin(GL11.GL_TRIANGLE_FAN, wr);
        vertex(wr, 0, 0, argb);
        for (int i = 0; i <= 72; i++) {
            double a = Math.toRadians(i * 5.0);
            vertex(wr, Math.cos(a) * r, Math.sin(a) * r, argb);
        }
        t.draw();
        done();
    }

    private void sector(float r0, float r1, float a0, float a1, int argb) {
        prep();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        begin(GL11.GL_TRIANGLE_STRIP, wr);
        int steps = 12;
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / steps);
            vertex(wr, Math.cos(a) * r0, Math.sin(a) * r0, argb);
            vertex(wr, Math.cos(a) * r1, Math.sin(a) * r1, argb);
        }
        t.draw();
        done();
    }

    private void triangle(float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        prep();
        Tessellator t = Tessellator.getInstance();
        WorldRenderer wr = t.getWorldRenderer();
        begin(GL11.GL_TRIANGLES, wr);
        vertex(wr, x1, y1, argb);
        vertex(wr, x2, y2, argb);
        vertex(wr, x3, y3, argb);
        t.draw();
        done();
    }

    // ---------------------------------------------- ingen klik i menuen

    @Override
    protected void handleMouseClick(Slot slotIn, int slotId, int clickedButton, int clickType) { }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException { }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
