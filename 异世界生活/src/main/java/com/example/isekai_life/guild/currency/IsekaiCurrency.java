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

@Mod.EventBusSubscriber(modid="isekai_life")
public class IsekaiCurrency extends Item {
    public final int value;
    public IsekaiCurrency(int value) { super(new Properties()); this.value=value; }
    public static long change(ServerPlayer p,long amount) {
        long balance = Math.addExact(person(p).getLong("walletBalance"),amount);
        if (balance<0) throw new IllegalArgumentException("余额不足");
        person(p).putLong("walletBalance",balance);
        sync(p,amount);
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
    public static final List<String> IDS=List.of("copper","silver","gold","platinum");
    public static Item coin(int i){
        return switch(i){
            case 0->ModItems.COPPER_COIN.get();
            case 1->ModItems.SILVER_COIN.get();
            case 2->ModItems.GOLD_COIN.get();
            case 3->ModItems.PLATINUM_COIN.get();
            default->throw new IllegalArgumentException("币种无效");
        };
    }
    public static long unit(int i){return ((IsekaiCurrency)coin(i)).value;}
    public static String format(long value){
        return value/10000+"金 "+value/100%100+"银 "+value%100+"铜";
    }
    public static int level(ServerPlayer p){
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        return h==null?0:h.getInt("level");
    }
    public static boolean remoteAllowed(ServerPlayer p){
        return p.isAlive()&&!p.isSpectator()&&p.isHolding(ModItems.ISEKAI_LEDGER.get())&&level(p)>=3;
    }
    public static void sync(ServerPlayer p,long delta){
        if(p instanceof net.minecraftforge.common.util.FakePlayer||p.connection==null)return;
        var d=person(p);
        int lv=level(p);
        String rank=d.contains("rank")?d.getString("rank"):"F";
        p.getPersistentData().putString("isekai:walletStatus",rank+lv);
        com.example.isekai_life.network.NetworkHandler.sendToPlayer(p,new com.example.isekai_life.network.SyncWalletPacket(
            d.getLong("walletBalance"),delta,lv,d.getBoolean("autoDeposit"),rank));
    }
    @SubscribeEvent public static void login(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p)sync(p,0);
    }
    @SubscribeEvent public static void world(net.minecraftforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e){
        if(e.getEntity() instanceof ServerPlayer p)sync(p,0);
    }
    @SubscribeEvent public static void update(net.minecraftforge.event.TickEvent.PlayerTickEvent e){
        if(e.phase==net.minecraftforge.event.TickEvent.Phase.END&&e.player instanceof ServerPlayer p&&p.tickCount%20==0){
            var d=person(p);
            String status=(d.contains("rank")?d.getString("rank"):"F")+level(p);
            if(!p.getPersistentData().getString("isekai:walletStatus").equals(status))sync(p,0);
        }
    }
    private static void remove(ServerPlayer p,Item item,int count){
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize()&&count>0;i++)
            if(inv.getItem(i).is(item))count-=inv.removeItem(i,count).getCount();
        inv.setChanged();
    }
    // Store overflow as counts. A large withdrawal must never allocate millions of stacks.
    private static void deliver(ServerPlayer p,int index,long count){
        var inv=p.getInventory();
        var box=child(person(p),"coinMail");
        var id=IDS.get(index);
        while(count>0){
            int n=(int)Math.min(64,count);
            var stack=new ItemStack(coin(index),n);
            if(inv.getFreeSlot()<0&&inv.getSlotWithRemainingSpace(stack)<0)break;
            int existing=inv.getSlotWithRemainingSpace(stack);
            if(existing>=0)stack.setCount(Math.min(n,64-inv.getItem(existing).getCount()));
            n=stack.getCount();
            if(n==0)break;
            inv.add(stack);
            count-=n-stack.getCount();
            if(!stack.isEmpty())break;
        }
        if(count>0)box.putLong(id,Math.addExact(box.getLong(id),count));
    }
    public static void collect(ServerPlayer p){
        var box=child(person(p),"coinMail");
        for(int i=0;i<4;i++){
            var id=IDS.get(i);
            long left=box.getLong(id);
            box.remove(id);
            deliver(p,i,left);
        }
        if(!box.isEmpty())say(p,"邮箱仍有硬币，请清理背包");
    }
    public static void reward(ServerPlayer p,int amount){
        if(level(p)>=3&&person(p).getBoolean("autoDeposit"))change(p,amount);
        else for(int i=3;i>=0;i--){
            deliver(p,i,amount/unit(i));
            amount%=unit(i);
        }
    }
    public static void bank(ServerPlayer p,String[] a){
        require(a.length>0,"无效操作");
        if(a[0].equals("depositAll")){depositAll(p);return;}
        if(a[0].equals("convert")){
            long sum=0;
            for(int i=0;i<4;i++)sum+=unit(i)*p.getInventory().countItem(coin(i));
            for(int i=0;i<4;i++)remove(p,coin(i),p.getInventory().countItem(coin(i)));
            for(int i=3;i>=0;i--){
                deliver(p,i,sum/unit(i));
                sum%=unit(i);
            }
            return;
        }
        require(a.length==3||a.length==2&&a[0].equals("deposit"),"请输入数量");
        int i=IDS.indexOf(a[1]);
        Item item=coin(i);
        int available=p.getInventory().countItem(item);
        int count=a.length==2?available:Integer.parseInt(a[2]);
        require(count>0,"数量必须大于零");
        if(a[0].equals("withdraw"))withdraw(p,item,count);
        else{
            require(a[0].equals("deposit")&&available>=count,"硬币不足");
            change(p,unit(i)*count);
            remove(p,item,count);
        }
    }
    public static void withdraw(ServerPlayer p,Item item,int count){
        int index=-1;
        for(int i=0;i<4;i++)if(item==coin(i))index=i;
        require(index>=0&&count>0,"请选择硬币和正数数量");
        Math.addExact(person(p).getCompound("coinMail").getLong(IDS.get(index)),count);
        change(p,-unit(index)*count);
        deliver(p,index,count);
        if(!person(p).getCompound("coinMail").isEmpty())say(p,"剩余硬币已寄至 /isekai_guild mail");
    }
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if(player instanceof ServerPlayer p) {
            try {
                change(p,(long)value*stack.getCount());
                stack.setCount(0);
            } catch(ArithmeticException e) { say(p,"钱包已满"); }
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
