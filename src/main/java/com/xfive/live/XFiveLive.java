package com.xfive.live;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Pintu masuk Forge. Mod ini hanya client: di server dedicated tidak melakukan apa-apa,
 * dan kelas client baru dimuat setelah dipastikan berjalan di client.
 */
@Mod(XFiveLive.FORGE_ID)
public final class XFiveLive {
    /** Id mod Forge (huruf kecil, angka, garis bawah). */
    public static final String FORGE_ID = "xfive_live";

    public XFiveLive() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            XFiveLiveClient.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
    }
}
