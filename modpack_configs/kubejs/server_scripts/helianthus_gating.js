// Copy to kubejs/server_scripts/. Needs AStages 2.5.3 and KubeJS 2001.6.5.
// Arguments: unique restriction id, AStages stage (astagesStage in stages.json), then what stays locked.
AStages.addRestrictionForDimension('helianthus/nether', 'novice_tier', 'minecraft:the_nether')
AStages.addRestrictionForItem('helianthus/enchanting', 'apprentice_tier', 'minecraft:enchanting_table', 'minecraft:anvil')
AStages.addRestrictionForDimension('helianthus/end', 'master_tier', 'minecraft:the_end')
AStages.addRestrictionForItem('helianthus/elytra', 'master_tier', 'minecraft:elytra')
