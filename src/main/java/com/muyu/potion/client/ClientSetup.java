package com.muyu.potion.client;

import com.muyu.potion.command.AstralCommand;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 客户端初始化设置
 *
 * /astral 改为纯客户端命令：视觉模式是客户端配置，
 * 服务端注册的命令在专用服务器上改不到客户端配置，还会因为 CLIENT 配置未加载而报错。
 */
public class ClientSetup {

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ClientSetup::clientSetup);
        MinecraftForge.EVENT_BUS.addListener(ClientSetup::onRegisterClientCommands);
    }

    private static void clientSetup(final FMLClientSetupEvent event) {
        // 注册Forge事件总线的事件监听器
        MinecraftForge.EVENT_BUS.register(new CameraEvents());
    }

    private static void onRegisterClientCommands(final RegisterClientCommandsEvent event) {
        AstralCommand.register(event.getDispatcher());
    }
}
