// warsmash-nx PC test (NX_DEBUG "<Map>@5:key:ESCAPE;<Map>@12:script:NxAITest.j@nxai_main;<Map>@600:quit"): watches
// the computer players of an AI map (OrcX02_06, OrcX03a, OrcX03b) for nxai_rounds x 30 s. Each round logs, for
// every player with units, the unit and building counts, gold and lumber, so a run shows whether the AIs build,
// train, attack (player 0's losses) and get the scripts' gold/lumber top-ups (TriggerRegisterPlayerStateEvent).
native NxLog takes string s returns nothing

globals
    integer nxai_round = 0
    integer nxai_rounds = 10
    integer array nxai_start
endglobals

function nxai_isStructure takes nothing returns boolean
    return IsUnitType(GetFilterUnit(), UNIT_TYPE_STRUCTURE) and GetWidgetLife(GetFilterUnit()) > 0.405
endfunction

function nxai_isAlive takes nothing returns boolean
    return GetWidgetLife(GetFilterUnit()) > 0.405
endfunction

function nxai_count takes player p, boolean structures returns integer
    local group g = CreateGroup()
    local integer n
    if structures then
        call GroupEnumUnitsOfPlayer(g, p, Condition(function nxai_isStructure))
    else
        call GroupEnumUnitsOfPlayer(g, p, Condition(function nxai_isAlive))
    endif
    set n = CountUnitsInGroup(g)
    call DestroyGroup(g)
    return n
endfunction

function nxai_tick takes nothing returns nothing
    local integer i = 0
    local integer units
    local string line = ""
    set nxai_round = nxai_round + 1
    loop
        exitwhen i > 11
        set units = nxai_count(Player(i), false)
        if units > 0 or nxai_start[i] > 0 then
            set line = line + " p" + I2S(i) + "[" + I2S(units) + "u " + I2S(nxai_count(Player(i), true)) + "b " + I2S(GetPlayerState(Player(i), PLAYER_STATE_RESOURCE_GOLD)) + "g " + I2S(GetPlayerState(Player(i), PLAYER_STATE_RESOURCE_LUMBER)) + "l]"
        endif
        set i = i + 1
    endloop
    call NxLog("NXTEST ai t+" + I2S(nxai_round * 30) + "s:" + line)
    if nxai_round >= nxai_rounds then
        call NxLog("NXTEST done")
    else
        call TimerStart(CreateTimer(), 30.0, false, function nxai_tick)
    endif
endfunction

function nxai_main takes nothing returns nothing
    local integer i = 0
    local string line = ""
    loop
        exitwhen i > 11
        set nxai_start[i] = nxai_count(Player(i), false)
        if nxai_start[i] > 0 then
            set line = line + " p" + I2S(i) + "[" + I2S(nxai_start[i]) + "u " + I2S(nxai_count(Player(i), true)) + "b " + I2S(GetPlayerState(Player(i), PLAYER_STATE_RESOURCE_GOLD)) + "g " + I2S(GetPlayerState(Player(i), PLAYER_STATE_RESOURCE_LUMBER)) + "l " + GetPlayerName(Player(i)) + "]"
        endif
        set i = i + 1
    endloop
    call NxLog("NXTEST ai start:" + line)
    call TimerStart(CreateTimer(), 30.0, false, function nxai_tick)
endfunction
