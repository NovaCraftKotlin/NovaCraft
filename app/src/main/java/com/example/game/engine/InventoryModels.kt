package com.example.game.engine

/**
 * Stackable inventory item representation used across Hotbar, Player Backpack,
 * placed Chests, Crafting Table 3x3 grid, and Furnaces.
 */
data class ItemStack(
    val type: BlockType = BlockType.AIR,
    val count: Int = 0,
    val durability: Int = type.maxDurability
) {
    val isEmpty: Boolean get() = type == BlockType.AIR || count <= 0

    val durabilityFraction: Float
        get() = if (type.maxDurability > 0) {
            (durability.toFloat() / type.maxDurability.toFloat()).coerceIn(0f, 1f)
        } else 1f

    fun normalized(): ItemStack = if (isEmpty) {
        EMPTY
    } else {
        val normDurability = if (type.maxDurability > 0) {
            durability.coerceIn(1, type.maxDurability)
        } else 0
        copy(
            count = count.coerceIn(1, type.maxStackSize),
            durability = normDurability
        )
    }

    companion object {
        val EMPTY = ItemStack(BlockType.AIR, 0, 0)

        fun of(type: BlockType, count: Int = type.maxStackSize): ItemStack {
            if (type == BlockType.AIR || count <= 0) return EMPTY
            return ItemStack(type, count.coerceIn(1, type.maxStackSize), type.maxDurability)
        }
    }
}

/**
 * Helper functions for manipulating mutable slot lists with Minecraft-like stack merging.
 */
object InventoryHelper {

    fun addStack(
        hotbar: MutableList<ItemStack>,
        main: MutableList<ItemStack>,
        incoming: ItemStack
    ): Boolean {
        if (incoming.isEmpty) return true
        var remaining = incoming.count
        val type = incoming.type
        val maxStack = type.maxStackSize

        // 1. Merge into existing hotbar stacks
        for (i in hotbar.indices) {
            val s = hotbar[i]
            if (!s.isEmpty && s.type == type && s.count < maxStack) {
                val add = minOf(remaining, maxStack - s.count)
                hotbar[i] = s.copy(count = s.count + add)
                remaining -= add
                if (remaining <= 0) return true
            }
        }
        // 2. Merge into existing main inventory stacks
        for (i in main.indices) {
            val s = main[i]
            if (!s.isEmpty && s.type == type && s.count < maxStack) {
                val add = minOf(remaining, maxStack - s.count)
                main[i] = s.copy(count = s.count + add)
                remaining -= add
                if (remaining <= 0) return true
            }
        }
        // 3. Place into empty hotbar slots
        for (i in hotbar.indices) {
            if (hotbar[i].isEmpty) {
                val add = minOf(remaining, maxStack)
                val dur = if (type.maxDurability > 0) incoming.durability.coerceIn(1, type.maxDurability) else 0
                hotbar[i] = ItemStack(type, add, dur)
                remaining -= add
                if (remaining <= 0) return true
            }
        }
        // 4. Place into empty main inventory slots
        for (i in main.indices) {
            if (main[i].isEmpty) {
                val add = minOf(remaining, maxStack)
                val dur = if (type.maxDurability > 0) incoming.durability.coerceIn(1, type.maxDurability) else 0
                main[i] = ItemStack(type, add, dur)
                remaining -= add
                if (remaining <= 0) return true
            }
        }
        return remaining < incoming.count
    }

    /**
     * Returns true only if the ENTIRE [incoming] stack can fit into [hotbar] + [main]
     * without overflowing or discarding any items.
     */
    fun canFitStack(
        hotbar: List<ItemStack>,
        main: List<ItemStack>,
        incoming: ItemStack
    ): Boolean {
        if (incoming.isEmpty) return true
        var remaining = incoming.count
        val type = incoming.type
        val maxStack = type.maxStackSize
        for (s in hotbar) {
            if (s.isEmpty) {
                remaining -= maxStack
            } else if (s.type == type && s.count < maxStack) {
                remaining -= (maxStack - s.count)
            }
            if (remaining <= 0) return true
        }
        for (s in main) {
            if (s.isEmpty) {
                remaining -= maxStack
            } else if (s.type == type && s.count < maxStack) {
                remaining -= (maxStack - s.count)
            }
            if (remaining <= 0) return true
        }
        return remaining <= 0
    }

    fun addToContainer(slots: MutableList<ItemStack>, incoming: ItemStack): ItemStack {
        if (incoming.isEmpty) return ItemStack.EMPTY
        var remaining = incoming.count
        val type = incoming.type
        val maxStack = type.maxStackSize

        for (i in slots.indices) {
            val s = slots[i]
            if (!s.isEmpty && s.type == type && s.count < maxStack) {
                val add = minOf(remaining, maxStack - s.count)
                slots[i] = s.copy(count = s.count + add)
                remaining -= add
                if (remaining <= 0) return ItemStack.EMPTY
            }
        }
        for (i in slots.indices) {
            if (slots[i].isEmpty) {
                val add = minOf(remaining, maxStack)
                val dur = if (type.maxDurability > 0) incoming.durability.coerceIn(1, type.maxDurability) else 0
                slots[i] = ItemStack(type, add, dur)
                remaining -= add
                if (remaining <= 0) return ItemStack.EMPTY
            }
        }
        val remDur = if (type.maxDurability > 0) incoming.durability.coerceIn(1, type.maxDurability) else 0
        return if (remaining > 0) ItemStack(type, remaining, remDur) else ItemStack.EMPTY
    }

    fun countAvailable(
        hotbar: List<ItemStack>,
        main: List<ItemStack>,
        type: BlockType
    ): Int {
        var total = 0
        for (s in hotbar) if (!s.isEmpty && s.type == type) total += s.count
        for (s in main) if (!s.isEmpty && s.type == type) total += s.count
        return total
    }

    fun consumeFromInventory(
        hotbar: MutableList<ItemStack>,
        main: MutableList<ItemStack>,
        type: BlockType,
        amount: Int
    ): Boolean {
        if (countAvailable(hotbar, main, type) < amount) return false
        var remaining = amount
        for (i in hotbar.indices) {
            val s = hotbar[i]
            if (!s.isEmpty && s.type == type) {
                val take = minOf(remaining, s.count)
                val left = s.count - take
                hotbar[i] = if (left <= 0) ItemStack.EMPTY else s.copy(count = left)
                remaining -= take
                if (remaining <= 0) return true
            }
        }
        for (i in main.indices) {
            val s = main[i]
            if (!s.isEmpty && s.type == type) {
                val take = minOf(remaining, s.count)
                val left = s.count - take
                main[i] = if (left <= 0) ItemStack.EMPTY else s.copy(count = left)
                remaining -= take
                if (remaining <= 0) return true
            }
        }
        return true
    }

    /**
     * Reduces tool/utility durability at [slotIndex] by [amount].
     * Returns true if the tool broke and the slot became empty.
     */
    fun consumeToolDurability(
        hotbar: MutableList<ItemStack>,
        slotIndex: Int,
        amount: Int = 1
    ): Boolean {
        if (slotIndex !in hotbar.indices || amount <= 0) return false
        val stack = hotbar[slotIndex]
        if (stack.isEmpty || stack.type.maxDurability <= 0) return false
        val nextDur = stack.durability - amount
        return if (nextDur <= 0) {
            hotbar[slotIndex] = ItemStack.EMPTY
            true
        } else {
            hotbar[slotIndex] = stack.copy(durability = nextDur)
            false
        }
    }
}
