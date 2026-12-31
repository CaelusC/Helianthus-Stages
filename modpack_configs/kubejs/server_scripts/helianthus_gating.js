// Copy to kubejs/server_scripts/, and kubejs/config/ next to it. Needs AStages 2.5.3 and KubeJS 2001.6.5.
// Default deny: every item of the denyMods is locked, and each stage opens what helianthus_allowlist.json lists for it.
// The stage names there are the astagesStage values of stages.json. An item listed twice opens with the earlier stage.
(function () {
    const AItemTag = Java.loadClass('com.alessandro.astages.api.tag.AItemTag')
    const allowlist = JsonIO.read('kubejs/config/helianthus_allowlist.json')
    // Without the list nothing would be locked, so do not start quietly
    if (!allowlist) throw new Error('kubejs/config/helianthus_allowlist.json is missing or not valid JSON')

    const opened = [allowlist.exempt]

    // Locks everything that is not opened before this stage
    function denyUntil(stage) {
        const restriction = AStages.addRestrictionForMod('helianthus/deny/' + stage, stage, allowlist.denyMods[0])
        // One by one: a list read from JSON would arrive as a single, unknown mod id
        allowlist.denyMods.forEach(mod => restriction.restrict(mod))
        opened.forEach(tier => {
            tier.tags.forEach(tag => restriction.ignoreTags(AItemTag.of(tag).getTag()))
            tier.items.forEach(item => restriction.ignoreItems(item))
        })
    }

    Object.keys(allowlist.stages).forEach(stage => {
        denyUntil(stage)
        opened.push(allowlist.stages[stage])
    })
    // Nothing grants this stage, so items missing from the list stay locked
    denyUntil(allowlist.unlistedStage)

    Object.keys(allowlist.dimensions).forEach(dimension =>
        AStages.addRestrictionForDimension('helianthus/dimension/' + dimension, allowlist.dimensions[dimension], dimension))
    console.info('Helianthus allowlist: ' + (opened.length - 1) + ' stages')
})()
