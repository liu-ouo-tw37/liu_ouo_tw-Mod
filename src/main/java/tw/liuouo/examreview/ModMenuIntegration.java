package tw.liuouo.examreview;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<Screen> getModConfigScreenFactory() {
        return parent -> {
            ConfigBuilder builder = ConfigBuilder.create()
                    .setParentScreen(parent)
                    .setTitle(Component.literal("Liu37模組設定"));

            ConfigEntryBuilder entryBuilder = builder.entryBuilder();
            ConfigCategory general = builder.getOrCreateCategory(Component.literal("一般設定"));

            general.addEntry(entryBuilder.startTextField(
                            Component.literal("WolframAlpha AppID (API Key)"),
                            ModConfig.get().wolframAppId)
                    .setDefaultValue("")
                    .setTooltip(Component.literal("請貼上您在 WolframAlpha 開發者中心申請的 AppID"))
                    .setSaveConsumer(newValue -> {
                        ModConfig.get().wolframAppId = newValue.trim();
                        ModConfig.save();
                    })
                    .build());

            general.addEntry(entryBuilder.startTextField(
                            Component.literal("OpenWeather API Key"),
                            ModConfig.get().weatherApiKey)
                    .setDefaultValue("")
                    .setTooltip(Component.literal("請貼上您在 OpenWeatherMap 申請的 API Key"))
                    .setSaveConsumer(newValue -> {
                        ModConfig.get().weatherApiKey = newValue.trim();
                        ModConfig.save();
                    })
                    .build());

            return builder.build();
        };
    }
}