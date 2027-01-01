// Test fixture: items that only one house may use, on top of the allowlist.
// AStages does not know houses. An operator grants the stage per player: /astages add <player> monopoly_greed
(function () {
    const monopolies = JsonIO.read('kubejs/config/helianthus_monopolies.json')
    if (!monopolies) throw new Error('kubejs/config/helianthus_monopolies.json is missing or not valid JSON')
    Object.keys(monopolies).forEach(house => monopolies[house].items.forEach(item =>
        AStages.addRestrictionForItem('helianthus/monopoly/' + house + '/' + item, monopolies[house].stage, item)))
    console.info('Helianthus monopolies: ' + Object.keys(monopolies).length + ' houses')
})()
