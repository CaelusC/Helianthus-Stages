// Copy to kubejs/server_scripts/.
// No Tree Punching empties the vanilla stone tool recipes. Quark brings them back, under its own ids and by replacing the
// vanilla ones, so cobblestone would skip the flint tools.
ServerEvents.recipes(event => {
    ['stone_sword', 'stone_pickaxe', 'stone_axe', 'stone_shovel', 'stone_hoe'].forEach(tool => {
        event.remove({ id: 'quark:tweaks/crafting/utility/tools/' + tool })
        event.remove({ id: 'minecraft:' + tool })
    })
})
