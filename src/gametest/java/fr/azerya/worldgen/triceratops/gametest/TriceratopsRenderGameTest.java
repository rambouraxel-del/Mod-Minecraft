package fr.azerya.worldgen.triceratops.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

import java.nio.file.Path;
import java.util.List;

/**
 * Visual check of the V10 Triceratops in a real client: one adult is placed on a superflat
 * world and each of the 7 clips is looped through {@code /triceratops anim}, with two
 * screenshots per clip a few ticks apart (to see motion), then a real death. Screenshots land
 * in {@code build/triceratops-screens/}. This test does not judge the images; a person or a
 * reviewer looks at them.
 */
public final class TriceratopsRenderGameTest implements FabricClientGameTest {
    private static final List<String> CLIPS = List.of("idle", "walk", "run", "graze", "attack", "hurt", "death");

    @Override
    public void runTest(ClientGameTestContext ctx) {
        Path out = Path.of(System.getProperty("azerya.screens", "triceratops-screens")).toAbsolutePath();
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getConnection().waitForChunksRender();
            ctx.runOnClient(mc -> mc.options.hideGui = true);
            var server = sp.getServer();
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("kill @e[type=!minecraft:player]");
            server.runCommand("summon azerya_worldgen:triceratops 0 -60 0 {NoAI:1b,Rotation:[90f,0f]}");
            // Side view, then a three-quarter front view.
            server.runCommand("tp @p 0 -58.6 -9 0 8");
            ctx.waitTicks(40);
            sp.getConnection().waitForChunksRender();
            shot(ctx, out, "00_spawn_side");
            for (String clip : CLIPS) {
                server.runCommand("execute positioned 0 -60 0 run triceratops anim " + clip);
                ctx.waitTicks(12);
                shot(ctx, out, "clip_" + clip + "_a");
                ctx.waitTicks(9);
                shot(ctx, out, "clip_" + clip + "_b");
            }
            server.runCommand("execute positioned 0 -60 0 run triceratops anim idle");
            server.runCommand("tp @p -6 -58.4 -6 -45 10");
            ctx.waitTicks(20);
            shot(ctx, out, "01_three_quarter_front");
            server.runCommand("tp @p 7 -58.4 5 135 10");
            ctx.waitTicks(20);
            shot(ctx, out, "02_three_quarter_back");
            server.runCommand("tp @p 0 -58.6 -9 0 8");
            server.runCommand("execute positioned 0 -60 0 run triceratops anim none");
            server.runCommand("kill @e[type=azerya_worldgen:triceratops]");
            ctx.waitTicks(6);
            shot(ctx, out, "death_real_t06");
            ctx.waitTicks(14);
            shot(ctx, out, "death_real_t20");
            ctx.waitTicks(14);
            shot(ctx, out, "death_real_t34");
        }
    }

    private static void shot(ClientGameTestContext ctx, Path dir, String name) {
        ctx.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix().withSize(960, 540).withDestinationDir(dir));
    }
}
