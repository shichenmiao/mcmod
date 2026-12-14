package com.example.isekai_life.guild.currency;
import com.example.isekai_life.guild.*;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.registry.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class IsekaiCurrency extends Item {
    public final int value;
    public IsekaiCurrency(int value) { super(new Properties()); this.value=value; }
    public static long change(ServerPlayer p,long amount) {
        long balance = Math.addExact(person(p).getLong("walletBalance"),amount);
        if (balance<0) throw new IllegalArgumentException("余额不足");
        person(p).putLong("walletBalance",balance);
        return balance;
    }
    public static long depositAll(ServerPlayer p){
        var inventory=p.getInventory();
        var slots=new ArrayList<Integer>();
        long amount=0;
        for(int i=0;i<inventory.getContainerSize();i++){
            var stack=inventory.getItem(i);
            if(!stack.isEmpty()&&stack.getItem() instanceof IsekaiCurrency coin&&!stack.is(ModItems.STARTER.get())){
                slots.add(i);
                amount=Math.addExact(amount,(long)coin.value*stack.getCount());
            }
        }
        // Validate the full sum before touching any inventory slot.
        change(p,amount);
        for(int i:slots)inventory.removeItemNoUpdate(i);
        inventory.setChanged();
        return amount;
    }
    public static void withdraw(ServerPlayer p, Item item,int count) {
        if (!(item instanceof IsekaiCurrency coin) || count<1 || count>64 || item==ModItems.STARTER.get())
            throw new IllegalArgumentException("请选择硬币，数量 1~64");
        change(p,-(long)coin.value*count);
        give(p,new ItemStack(item,count));
    }
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if(player instanceof ServerPlayer p) {
            try {
                say(p,"余额 "+change(p,(long)value*stack.getCount()));
                stack.setCount(0);
            } catch(ArithmeticException e) { say(p,"钱包已满"); }
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
