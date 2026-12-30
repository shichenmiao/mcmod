package com.example.isekai_life.guild.companion;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.dispatch.DispatchService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.*;

public class CompanionMenu extends AbstractContainerMenu {
    public static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(ForgeRegistries.MENU_TYPES,"isekai_life");
    public static final RegistryObject<MenuType<CompanionMenu>> TYPE=MENUS.register("companion",()->IForgeMenuType.create(CompanionMenu::new));
    public final CompanionEntity companion;
    public final String role,trait;
    public final boolean remote;
    // Indexed by EquipmentSlot ordinal, followed by the three persisted charm slots.
    private static final int[][] GEAR_POS={{94,39},{94,79},{10,89},{10,69},{10,49},{10,29},{114,29},{114,59},{114,89}};
    private final SimpleContainer gear=new SimpleContainer(9);
    private final ContainerData stats=new SimpleContainerData(8);
    private final ItemStack[] last=new ItemStack[9];
    public int stat(int i){return stats.get(i);}
    public static void open(ServerPlayer p,CompanionEntity c){
        if(available(p,c)&&c.distanceToSqr(p)<=36)open(p,c,false);
    }
    private static boolean available(ServerPlayer p,CompanionEntity c){
        return c!=null&&c.isAlive()&&p.level()==c.level()&&p.getUUID().equals(c.contractOwner())
            &&!DispatchService.away(p,c.id());
    }
    private static boolean inHall(ServerPlayer p){
        var hall=GuildHallSavedData.get(p).find(p.getUUID());
        return hall!=null&&Guild.local(p,hall);
    }
    public static void openFromDesk(ServerPlayer p,CompanionEntity c){
        if(available(p,c)&&inHall(p))open(p,c,true);
    }
    private static void open(ServerPlayer p,CompanionEntity c,boolean remote){
        String role=c.profile.getString("role"),trait=c.profile.getString("trait");
        NetworkHooks.openScreen(p,new SimpleMenuProvider((id,inv,user)->new CompanionMenu(id,inv,c,role,trait,remote),
            c.getDisplayName()),buf->{
                buf.writeInt(c.getId());
                buf.writeUtf(role);
                buf.writeUtf(trait);
                buf.writeBoolean(remote);
            });
    }
    private CompanionMenu(int id,Inventory inv,FriendlyByteBuf data){
        this(id,inv,inv.player.level().getEntity(data.readInt()) instanceof CompanionEntity c?c:null,data.readUtf(),data.readUtf(),data.readBoolean());
    }
    private CompanionMenu(int id,Inventory inv,CompanionEntity c,String role,String trait,boolean remote){
        super(TYPE.get(),id);
        this.companion=c;
        this.role=role;
        this.trait=trait;
        this.remote=remote;
        if(c!=null&&!inv.player.level().isClientSide){
            for(int i=0;i<9;i++){
                var stack=i<6?c.getItemBySlot(EquipmentSlot.values()[i]):ItemStack.of(c.profile.getCompound(Gear.keyAt(i-6)));
                if(Gear.intrinsic(stack))stack=ItemStack.EMPTY;
                gear.setItem(i,stack.copy());
                last[i]=stack.copy();
            }
            gear.addListener(unused->flush());
            updateStats();
        }
        for(int i=0;i<9;i++){
            int index=i;
            addSlot(new Slot(gear,i,GEAR_POS[i][0],GEAR_POS[i][1]){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack s){
                    if(Gear.intrinsic(s))return false;
                    if(index>=6)return Gear.charm(s);
                    if(index==0&&role.equals("lancer"))return Gear.spear(s);
                    return index<2||Mob.getEquipmentSlotForItem(s)==EquipmentSlot.values()[index];
                }
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(inv,(i+9)%36,51+i%9*18,132+i/9*18+(i>=27?4:0)));
        addDataSlots(stats);
    }
    private void flush(){
        boolean changed=false;
        for(int i=0;i<9;i++){
            var stack=gear.getItem(i);
            if(ItemStack.matches(last[i],stack))continue;
            last[i]=stack.copy();
            if(i<6)companion.setItemSlot(EquipmentSlot.values()[i],stack.copy());
            else{
                companion.profile.put(Gear.keyAt(i-6),stack.save(new CompoundTag()));
                changed=true;
            }
        }
        if(changed)companion.gear.refresh(companion);
    }
    private void updateStats(){
        stats.set(0,companion.profile.getInt("bond"));
        stats.set(1,Math.round(companion.getHealth()));
        stats.set(2,Math.round(companion.getMaxHealth()));
        stats.set(3,Math.round((float)companion.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)));
        stats.set(4,companion.getArmorValue());
        stats.set(5,switch(companion.profile.getString("job")){
            case "" -> 0;
            case "guard" -> 1;
            default -> 2;
        });
        stats.set(6,companion.down()?1:0);
        stats.set(7,companion.resting()&&!companion.down()?1:0);
    }
    @Override public void broadcastChanges(){
        if(companion!=null&&!companion.level().isClientSide){
            // Combat can damage or break equipment while the menu is open.
            for(int i=0;i<6;i++){
                var live=companion.getItemBySlot(EquipmentSlot.values()[i]);
                if(Gear.intrinsic(live))live=ItemStack.EMPTY;
                if(!ItemStack.matches(live,last[i])){
                    last[i]=live.copy();
                    gear.setItem(i,live.copy());
                }
            }
            updateStats();
        }
        super.broadcastChanges();
    }
    @Override public boolean stillValid(Player p){
        // A remote client may not be tracking the entity. The server validates every interaction.
        if(p.level().isClientSide)return remote||companion!=null&&companion.isAlive()&&p.distanceToSqr(companion)<=36;
        return p instanceof ServerPlayer server&&available(server,companion)
            &&(p.distanceToSqr(companion)<=36||remote&&inHall(server));
    }
    @Override public ItemStack quickMoveStack(Player user,int index){
        if(!stillValid(user)||index<0||index>=slots.size())return ItemStack.EMPTY;
        Slot slot=slots.get(index);
        var stack=slot.getItem();
        if(stack.isEmpty())return ItemStack.EMPTY;
        var copy=stack.copy();
        if(index<9){
            if(!moveItemStackTo(stack,9,45,true))return ItemStack.EMPTY;
        }else{
            int dest=Gear.charm(stack)?6:Mob.getEquipmentSlotForItem(stack).ordinal();
            if(!moveItemStackTo(stack,dest,dest==6?9:dest+1,false))return ItemStack.EMPTY;
        }
        if(stack.isEmpty())slot.set(ItemStack.EMPTY);else slot.setChanged();
        return copy;
    }
    @Override public boolean clickMenuButton(Player player,int action){
        if(!(player instanceof ServerPlayer p)||!stillValid(p))return false;
        if(action==0){
            var h=GuildHallSavedData.get(p).find(p.getUUID());
            if(h==null)return false;
            var team=CompanionManager.roster(p);
            boolean follow=!companion.profile.getString("job").isEmpty();
            if(follow&&team.getAllKeys().stream().filter(k->team.getCompound(k).getString("job").isEmpty()).count()>=Math.min(4,h.getInt("level"))){
                Guild.say(p,"同行人数已满");return false;
            }
            var job=follow?"":"guard";
            companion.profile.putString("job",job);
            team.getCompound(companion.id()).putString("job",job);
            companion.profile.putLong("home",companion.blockPosition().asLong());
            companion.getNavigation().stop();
        }else if(action==1){
            if(companion.down()&&companion.time()<=companion.profile.getLong("down"))companion.rescue();
            else{
                for(var food:p.getInventory().items)if(food.is(Items.COOKED_BEEF)){
                    food.shrink(1);
                    companion.heal(8);
                    companion.bond(p,companion.id().equals("shichen_clone")?10:5);
                    broadcastChanges();
                    return true;
                }
                Guild.say(p,"背包里需要熟牛排");
                return false;
            }
        }else return false;
        broadcastChanges();
        return true;
    }
}
