// Copy to kubejs/server_scripts/, and kubejs/config/ next to it. Needs AStages 2.5.3 and KubeJS 2001.6.5.
// Default deny: every item of the denyMods is locked, and each stage opens what helianthus_allowlist.json lists for it.
// The stage names there are the astagesStage values of stages.json. An item listed twice opens with the earlier stage.
// Optional per stage: mods opens whole mods, except items that a later stage names; recipes opens the recipes of a namespace.
(function () {
    const AItemTag = Java.loadClass('com.alessandro.astages.api.tag.AItemTag')
    const allowlist = JsonIO.read('kubejs/config/helianthus_allowlist.json')
    // Without the list nothing would be locked, so do not start quietly
    if (!allowlist) throw new Error('kubejs/config/helianthus_allowlist.json is missing or not valid JSON')

    const opened = []
    const openMods = {}
    const openItems = {}

    // Calls back for each item that exists, so one missing mod or typo does not stop the script
    function eachItem(tier, callback) {
        tier.items.forEach(item => {
            if (Item.exists(item)) callback(item)
            else console.warn('Helianthus allowlist: unknown item ' + item)
        })
    }

    function open(tier) {
        opened.push(tier)
        ;(tier.mods || []).forEach(mod => { openMods[mod] = true })
        tier.items.forEach(item => { openItems[item] = true })
    }

    // Locks everything that is not opened before this stage
    function denyUntil(stage) {
        const restriction = AStages.addRestrictionForMod('helianthus/deny/' + stage, stage, allowlist.denyMods[0])
        // One by one: a list read from JSON would arrive as a single, unknown mod id
        allowlist.denyMods.forEach(mod => restriction.restrict(mod))
        Object.keys(allowlist.stages).forEach(name => (allowlist.stages[name].mods || []).forEach(mod => {
            if (!openMods[mod]) restriction.restrict(mod)
        }))
        opened.forEach(tier => {
            tier.tags.forEach(tag => restriction.ignoreTags(AItemTag.of(tag).getTag()))
            eachItem(tier, item => restriction.ignoreItems(item))
        })
    }

    open(allowlist.exempt)
    Object.keys(allowlist.stages).forEach(stage => {
        const tier = allowlist.stages[stage]
        denyUntil(stage)
        // The mod is open already, but this item of it waits for its own stage
        eachItem(tier, item => {
            if (openMods[item.split(':')[0]] && !openItems[item]) AStages.addRestrictionForItem('helianthus/item/' + item, stage, item)
        })
        ;(tier.recipes || []).forEach(mod => AStages.addRestrictionForModRecipe('helianthus/recipes/' + mod, stage, mod))
        open(tier)
    })
    // Nothing grants this stage, so items missing from the list stay locked
    denyUntil(allowlist.unlistedStage)

    Object.keys(allowlist.dimensions).forEach(dimension =>
        AStages.addRestrictionForDimension('helianthus/dimension/' + dimension, allowlist.dimensions[dimension], dimension))
    console.info('Helianthus allowlist: ' + (opened.length - 1) + ' stages')
})()
