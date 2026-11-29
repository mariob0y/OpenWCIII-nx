// warsmash-nx PC test: a hub revisit (OrcX02 -> OrcX02_02 -> OrcX02). The zone maps save the zone they leave
// (SaveAndChangeLevelBJ / SaveAndLoadGameBJ into Blizzard\Zones\<map>.w3z) and load that save when the hero comes
// back, so the hub must come back as it was left. NX_DEBUG:
//   OrcX02@5:key:ESCAPE;
//   OrcX02@30:script:NxHubTest.j@nxhub_leave,udg_TransitionTarget=2,udg_TransitionTargetArea=1,gg_trg_Transition;
//   OrcX02_02@5:key:ESCAPE;
//   OrcX02_02@20:heroes,udg_TransitionTarget=1,udg_TransitionTargetArea=1,gg_trg_Transition;
//   OrcX02@50:script:NxHubTest.j@nxhub_back,heroes;OrcX02@55:quit
// nxhub_back runs only once the hub is loaded again; a hub loaded fresh (no save) shows the start gold and no
// sheep.
native NxLog takes string s returns nothing

globals
    real nxhub_x = 0
    real nxhub_y = 0
endglobals

function nxhub_isSheep takes nothing returns boolean
    return GetUnitTypeId(GetFilterUnit()) == 'nshe' and GetWidgetLife(GetFilterUnit()) > 0.405
endfunction

function nxhub_sheep takes nothing returns integer
    local group g = CreateGroup()
    local integer n
    call GroupEnumUnitsOfPlayer(g, Player(PLAYER_NEUTRAL_PASSIVE), Condition(function nxhub_isSheep))
    set n = CountUnitsInGroup(g)
    call DestroyGroup(g)
    return n
endfunction

function nxhub_leave takes nothing returns nothing
    local location l = GetCameraTargetPositionLoc()
    local integer i = 0
    set nxhub_x = GetLocationX(l)
    set nxhub_y = GetLocationY(l)
    call RemoveLocation(l)
    // markers a fresh hub would not have: 3 sheep and 7777 gold
    loop
        exitwhen i >= 3
        call CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'nshe', nxhub_x + 64 * i, nxhub_y, 0)
        set i = i + 1
    endloop
    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 7777)
    call NxLog("NXTEST hub leave: sheep " + I2S(nxhub_sheep()) + " gold " + I2S(GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD)) + " zone " + I2S(udg_Zone))
endfunction

// the transitions carry the gold in the game cache (CurrentGold under udg_TransitionKey): logged in the zone too
function nxhub_cachedGold takes nothing returns string
    return I2S(GetStoredInteger(bj_lastCreatedGameCache, udg_TransitionKey, "CurrentGold"))
endfunction

function nxhub_zone takes nothing returns nothing
    call NxLog("NXTEST hub zone: gold " + I2S(GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD)) + " (expect 7777) cached " + nxhub_cachedGold() + " key " + udg_TransitionKey)
endfunction

function nxhub_back takes nothing returns nothing
    call NxLog("NXTEST hub back: sheep " + I2S(nxhub_sheep()) + " (expect 3) gold " + I2S(GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD)) + " (expect 7777) cached " + nxhub_cachedGold() + " zone " + I2S(udg_Zone) + " source " + I2S(udg_TransitionSource) + " (expect 2)")
    call NxLog("NXTEST done")
endfunction
