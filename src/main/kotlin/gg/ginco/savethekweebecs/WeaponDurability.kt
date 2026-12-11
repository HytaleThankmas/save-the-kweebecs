package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Archetype
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.system.EntityEventSystem
import com.hypixel.hytale.server.core.event.events.ecs.InventoryChangeEvent
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.container.ItemContainer
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/**
 * Round gear never wears out. The server has no switch for durability loss outside Creative mode,
 * so every inventory change in a round world puts worn stacks straight back to full.
 */
object WeaponDurability {
    fun restore(container: ItemContainer) {
        for (slot in 0 until container.capacity.toInt()) {
            val index = slot.toShort()
            val stack = container.getItemStack(index) ?: continue
            if (stack.isEmpty || stack.isUnbreakable || stack.durability >= stack.maxDurability) continue
            container.replaceItemStackInSlot(index, stack, stack.withDurability(stack.maxDurability))
        }
    }

    fun restore(store: Store<EntityStore>, player: Ref<EntityStore>) =
        restore(InventoryComponent.getCombined(store, player, *InventoryComponent.EVERYTHING))

    class Gate : EntityEventSystem<EntityStore, InventoryChangeEvent>(InventoryChangeEvent::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: InventoryChangeEvent,
        ) {
            if (!BlockGate.gated(store.externalData.world.name)) return
            restore(event.itemContainer)
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }
}
