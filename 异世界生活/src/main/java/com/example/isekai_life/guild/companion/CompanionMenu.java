package com.example.isekai_life.guild.companion;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.data.GuildHallSavedData;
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
    public final String role;
    private final SimpleContainer gear=new SimpleContainer(9);
    private final ContainerData stats=new SimpleContainerData(6);
    private final ItemStack[] last=new ItemStack[9];
    public int stat(int i){return stats.get(i);}
    public static void open(ServerPlayer p,CompanionEntity c){
        if(!p.getUUID().equals(c.contractOwner())||c.distanceToSqr(p)>36)return;
        NetworkHooks.openScreen(p,new SimpleMenuProvider((id,inv,user)->new CompanionMenu(id,inv,c,c.profile.getString("role")),
            c.getDisplayName()),buf->{buf.writeInt(c.getId());buf.writeUtf(c.profile.getString("role"));});
    }
    private CompanionMenu(int id,Inventory inv,FriendlyByteBuf data){
        this(id,inv,inv.player.level().getEntity(data.readInt()) instanceof CompanionEntity c?c:null,data.readUtf());
    }
    public CompanionMenu(int id,Inventory inv,CompanionEntity c,String role){
        super(TYPE.get(),id);
        this.companion=c;
        this.role=role;
        if(!inv.player.level().isClientSide){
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
            addSlot(new Slot(gear,i,9+i*18,85){
                @Override public int getMaxStackSize(){return 1;}
                @Override public boolean mayPlace(ItemStack s){
                    if(Gear.intrinsic(s))return false;
                    if(index>=6)return Gear.charm(s);
                    if(index==0&&role.equals("lancer"))return Gear.spear(s);
                    return index<2||Mob.getEquipmentSlotForItem(s)==EquipmentSlot.values()[index];
                }
            });
        }
        for(int i=0;i<36;i++)addSlot(new Slot(inv,(i+9)%36,9+i%9*18,119+i/9*18+(i>=27?4:0)));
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
        stats.set(5,companion.profile.getString("job").isEmpty()?0:1);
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
        return companion!=null&&companion.isAlive()&&p.level()==companion.level()&&p.distanceToSqr(companion)<=36
            &&(p.level().isClientSide||p.getUUID().equals(companion.contractOwner()));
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
