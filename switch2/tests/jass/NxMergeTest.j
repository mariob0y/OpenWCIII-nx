// warsmash-nx PC test (targets are neutral hostile, Player(12): player 1 is an unused slot in OrcX01_02 and
// counts as passive, so attacks and Devour on its units are refused)
// warsmash-nx PC test (NX_DEBUG "OrcX01_02@10:script:NxMergeTest.j@nxm2_main;OrcX01_02@90:quit"): what the
// 2026-11-28 OpenWCIII merge brought to the Founding of Durotar and nobody had seen working there yet:
// Battlestations / Stand Down, kodo Devour (cargo), Reinforced Defenses (rart), Sundering Blades (Aaab, nx),
// Cairne's and Samuro's kits, UnitUseItem (nx). Phases run one after another at the camera; every result is a
// line starting "NXTEST" on stderr.
native NxLog takes string s returns nothing

globals
    real nxm2_x = 0
    real nxm2_y = 0
    unit array nxm2_u
    real nxm2_loss1 = 0
    real nxm2_knightLoss1 = 0
    integer nxm2_hits = 0
    integer nxm2_hits1 = 0
endglobals

function nxm2_b2s takes boolean b returns string
    if b then
        return "true"
    endif
    return "false"
endfunction

function nxm2_life takes unit u returns string
    return I2S(R2I(GetWidgetLife(u)))
endfunction

function nxm2_lvl takes unit u, integer id returns string
    return I2S(GetUnitAbilityLevel(u, id))
endfunction

function nxm2_make takes integer i, integer p, integer id, real dx, real dy returns unit
    set nxm2_u[i] = CreateUnit(Player(p), id, nxm2_x + dx, nxm2_y + dy, 0)
    call SetUnitAcquireRange(nxm2_u[i], 0)
    return nxm2_u[i]
endfunction

function nxm2_clear takes integer n returns nothing
    local integer i = 0
    loop
        exitwhen i >= n
        if nxm2_u[i] != null then
            call RemoveUnit(nxm2_u[i])
            set nxm2_u[i] = null
        endif
        set i = i + 1
    endloop
endfunction

// ---------------------------------------------------------------- phase 5: UnitUseItem
function nxm2_p5check takes nothing returns nothing
    call NxLog("NXTEST use item: life after the potion " + nxm2_life(nxm2_u[0]) + " (from 300)")
    call nxm2_clear(4)
    call NxLog("NXTEST done")
endfunction

function nxm2_p5 takes nothing returns nothing
    local item potion
    local item other
    call nxm2_make(0, 0, 'Obla', 0, 0)
    call SetWidgetLife(nxm2_u[0], 300)
    set potion = UnitAddItemById(nxm2_u[0], 'phea')
    set other = CreateItem('phea', nxm2_x + 400, nxm2_y)
    call NxLog("NXTEST use item: carried " + nxm2_b2s(UnitUseItem(nxm2_u[0], potion)) + " (expect true), not carried " + nxm2_b2s(UnitUseItem(nxm2_u[0], other)) + " (expect false)")
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p5check)
endfunction

// ---------------------------------------------------------------- phase 4: Samuro
function nxm2_p4storm takes nothing returns nothing
    call NxLog("NXTEST bladestorm: BOww " + nxm2_lvl(nxm2_u[0], 'BOww') + " footmen " + nxm2_life(nxm2_u[1]) + " " + nxm2_life(nxm2_u[2]) + " (from 420)")
    call nxm2_clear(4)
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p5)
endfunction

function nxm2_p4walk takes nothing returns nothing
    call NxLog("NXTEST wind walk: BOwk " + nxm2_lvl(nxm2_u[0], 'BOwk') + " invisible to player 1 " + nxm2_b2s(IsUnitInvisible(nxm2_u[0], Player(1))) + " (expect 1 true)")
    call UnitRemoveAbility(nxm2_u[0], 'BOwk')
    call NxLog("NXTEST p4 orders: bladestorm " + nxm2_b2s(IssueImmediateOrder(nxm2_u[0], "whirlwind")))
    call TimerStart(CreateTimer(), 3.0, false, function nxm2_p4storm)
endfunction

function nxm2_p4 takes nothing returns nothing
    call nxm2_make(0, 0, 'Osam', 0, 0)
    call SetHeroLevel(nxm2_u[0], 10, false)
    call SelectHeroSkill(nxm2_u[0], 'AOwk')
    call SelectHeroSkill(nxm2_u[0], 'AOcr')
    call SelectHeroSkill(nxm2_u[0], 'AOmi')
    call SelectHeroSkill(nxm2_u[0], 'AOww')
    call SetUnitState(nxm2_u[0], UNIT_STATE_MANA, 1000)
    call nxm2_make(1, 1, 'hfoo', 100, 0)
    call nxm2_make(2, 1, 'hfoo', 0, 120)
    call PauseUnit(nxm2_u[1], true)
    call PauseUnit(nxm2_u[2], true)
    call NxLog("NXTEST samuro skills: AOwk " + nxm2_lvl(nxm2_u[0], 'AOwk') + " AOcr " + nxm2_lvl(nxm2_u[0], 'AOcr') + " AOmi " + nxm2_lvl(nxm2_u[0], 'AOmi') + " AOww " + nxm2_lvl(nxm2_u[0], 'AOww') + " windwalk order " + nxm2_b2s(IssueImmediateOrder(nxm2_u[0], "windwalk")))
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p4walk)
endfunction

// ---------------------------------------------------------------- phase 3: Cairne
function nxm2_p3reborn takes nothing returns nothing
    call NxLog("NXTEST reincarnation: alive " + nxm2_b2s(GetWidgetLife(nxm2_u[0]) > 0.405) + " life " + nxm2_life(nxm2_u[0]) + " (expect true)")
    call nxm2_clear(6)
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p4)
endfunction

function nxm2_p3stomp takes nothing returns nothing
    call NxLog("NXTEST war stomp: footman BPSE " + nxm2_lvl(nxm2_u[1], 'BPSE') + " life " + nxm2_life(nxm2_u[1]) + " endurance aura on the grunt BOae " + nxm2_lvl(nxm2_u[4], 'BOae'))
    call UnitDamageTarget(nxm2_u[5], nxm2_u[0], 99999, true, false, ATTACK_TYPE_CHAOS, DAMAGE_TYPE_NORMAL, null)
    call NxLog("NXTEST reincarnation: right after the killing blow life " + nxm2_life(nxm2_u[0]))
    call TimerStart(CreateTimer(), 10.0, false, function nxm2_p3reborn)
endfunction

function nxm2_p3wave takes nothing returns nothing
    call NxLog("NXTEST shockwave: footmen " + nxm2_life(nxm2_u[1]) + " " + nxm2_life(nxm2_u[2]) + " " + nxm2_life(nxm2_u[3]) + " (from 420)")
    call SetUnitPosition(nxm2_u[1], nxm2_x + 80, nxm2_y)
    call NxLog("NXTEST p3 orders: stomp " + nxm2_b2s(IssueImmediateOrder(nxm2_u[0], "stomp")))
    call TimerStart(CreateTimer(), 0.7, false, function nxm2_p3stomp)
endfunction

function nxm2_p3 takes nothing returns nothing
    call nxm2_make(0, 0, 'Ocb2', 0, 0)
    call SetHeroLevel(nxm2_u[0], 10, false)
    call SelectHeroSkill(nxm2_u[0], 'AOs2')
    call SelectHeroSkill(nxm2_u[0], 'AOw2')
    call SelectHeroSkill(nxm2_u[0], 'AOr2')
    call SelectHeroSkill(nxm2_u[0], 'AOr3')
    call SetUnitState(nxm2_u[0], UNIT_STATE_MANA, 1000)
    call nxm2_make(1, 1, 'hfoo', 300, 0)
    call nxm2_make(2, 1, 'hfoo', 450, 0)
    call nxm2_make(3, 1, 'hfoo', 600, 0)
    call PauseUnit(nxm2_u[1], true)
    call PauseUnit(nxm2_u[2], true)
    call PauseUnit(nxm2_u[3], true)
    call nxm2_make(4, 0, 'ogru', -150, 0)
    call nxm2_make(5, 1, 'hfoo', 0, -900)
    call PauseUnit(nxm2_u[5], true)
    call NxLog("NXTEST cairne skills: AOs2 " + nxm2_lvl(nxm2_u[0], 'AOs2') + " AOw2 " + nxm2_lvl(nxm2_u[0], 'AOw2') + " AOr2 " + nxm2_lvl(nxm2_u[0], 'AOr2') + " AOr3 " + nxm2_lvl(nxm2_u[0], 'AOr3') + " shockwave order " + nxm2_b2s(IssuePointOrder(nxm2_u[0], "shockwave", nxm2_x + 600, nxm2_y)))
    call TimerStart(CreateTimer(), 2.5, false, function nxm2_p3wave)
endfunction

// ---------------------------------------------------------------- phase 2: Sundering Blades
// the 8 s windows can hold a different number of hits: compare the damage per hit
function nxm2_perHit takes real loss, integer hits returns string
    if hits <= 0 then
        return "no hits"
    endif
    return R2S(loss / hits) + " per hit (" + I2S(hits) + " hits)"
endfunction

function nxm2_p2second takes nothing returns nothing
    local real loss = 535 - GetWidgetLife(nxm2_u[1])
    call NxLog("NXTEST sundering blades: rifleman lost " + nxm2_perHit(nxm2_knightLoss1, nxm2_hits1) + " without Rhsb, " + nxm2_perHit(loss, nxm2_hits - nxm2_hits1) + " with (expect about 15% more per hit)")
    call nxm2_clear(2)
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p3)
endfunction

function nxm2_p2first takes nothing returns nothing
    set nxm2_knightLoss1 = 535 - GetWidgetLife(nxm2_u[1])
    set nxm2_hits1 = nxm2_hits
    call SetWidgetLife(nxm2_u[1], 535)
    call SetPlayerTechResearched(Player(0), 'Rhsb', 1)
    call TimerStart(CreateTimer(), 8.0, false, function nxm2_p2second)
endfunction

// orders on a unit made this tick are refused: player 0 does not see it yet (fog of war), as in Warcraft III
function nxm2_p2attack takes nothing returns nothing
    call NxLog("NXTEST p2: knight Ahsb " + nxm2_lvl(nxm2_u[0], 'Ahsb') + " attack " + nxm2_b2s(IssueTargetOrder(nxm2_u[0], "attack", nxm2_u[1])))
    call TimerStart(CreateTimer(), 8.0, false, function nxm2_p2first)
endfunction

function nxm2_p2hit takes nothing returns nothing
    set nxm2_hits = nxm2_hits + 1
endfunction

function nxm2_p2 takes nothing returns nothing
    local trigger t = CreateTrigger()
    call nxm2_make(0, 0, 'hkni', 0, 0)
    call nxm2_make(1, 12, 'hrif', 90, 0)
    call PauseUnit(nxm2_u[1], true)
    call TriggerRegisterUnitEvent(t, nxm2_u[1], EVENT_UNIT_DAMAGED)
    call TriggerAddAction(t, function nxm2_p2hit)
    call TimerStart(CreateTimer(), 2.0, false, function nxm2_p2attack)
endfunction

// ---------------------------------------------------------------- phase 1: burrow, kodo, reinforced defenses
function nxm2_p1unload takes nothing returns nothing
    call NxLog("NXTEST stand down: peons loaded " + nxm2_b2s(IsUnitLoaded(nxm2_u[1])) + " " + nxm2_b2s(IsUnitLoaded(nxm2_u[2])) + " hidden " + nxm2_b2s(IsUnitHidden(nxm2_u[1])) + " (expect false false false)")
    call nxm2_clear(8)
    call TimerStart(CreateTimer(), 1.0, false, function nxm2_p2)
endfunction

function nxm2_p1check takes nothing returns nothing
    call NxLog("NXTEST battlestations: peons loaded " + nxm2_b2s(IsUnitLoaded(nxm2_u[1])) + " " + nxm2_b2s(IsUnitLoaded(nxm2_u[2])) + " hidden " + nxm2_b2s(IsUnitHidden(nxm2_u[1])) + " (expect true true true)")
    call NxLog("NXTEST kodo devour: footman hidden " + nxm2_b2s(IsUnitHidden(nxm2_u[4])) + " life " + nxm2_life(nxm2_u[4]) + " (expect true, falling)")
    call NxLog("NXTEST p1 orders: standdown " + nxm2_b2s(IssueImmediateOrder(nxm2_u[0], "standdown")))
    call TimerStart(CreateTimer(), 4.0, false, function nxm2_p1unload)
endfunction

function nxm2_p1devour takes nothing returns nothing
    call NxLog("NXTEST p1 devour target at " + I2S(R2I(GetUnitX(nxm2_u[4]) - nxm2_x)) + "," + I2S(R2I(GetUnitY(nxm2_u[4]) - nxm2_y)) + " kodo at " + I2S(R2I(GetUnitX(nxm2_u[3]) - nxm2_x)) + "," + I2S(R2I(GetUnitY(nxm2_u[3]) - nxm2_y)) + " (placed at -100,0 / -220,0) visible to player 0 " + nxm2_b2s(IsUnitVisible(nxm2_u[4], Player(0))))
    call NxLog("NXTEST p1 orders: devour " + nxm2_b2s(IssueTargetOrder(nxm2_u[3], "devour", nxm2_u[4])))
endfunction

function nxm2_p1 takes nothing returns nothing
    local real before
    call nxm2_make(0, 0, 'otrb', 600, 0)
    call nxm2_make(1, 0, 'opeo', 450, 150)
    call nxm2_make(2, 0, 'opeo', 450, -150)
    // next to the spot phase 2 uses: at -600 / -480 both units were shoved off their spots and player 0 never
    // saw the footman (2026-11-29), most likely a cliff between them
    call nxm2_make(3, 0, 'okod', -220, 0)
    call nxm2_make(4, 12, 'hfoo', -100, 0)
    call PauseUnit(nxm2_u[4], true)
    call NxLog("NXTEST p1 orders: battlestations " + nxm2_b2s(IssueImmediateOrder(nxm2_u[0], "battlestations")))
    call TimerStart(CreateTimer(), 2.5, false, function nxm2_p1devour)
    // Reinforced Defenses: the same pierce hit on a burrow before and after Rorb (armor -> fortified)
    call nxm2_make(5, 0, 'otrb', 900, 600)
    call nxm2_make(6, 1, 'hrif', 900, -900)
    call PauseUnit(nxm2_u[6], true)
    set before = GetWidgetLife(nxm2_u[5])
    call UnitDamageTarget(nxm2_u[6], nxm2_u[5], 100, true, false, ATTACK_TYPE_PIERCE, DAMAGE_TYPE_NORMAL, null)
    set nxm2_loss1 = before - GetWidgetLife(nxm2_u[5])
    call SetPlayerTechResearched(Player(0), 'Rorb', 1)
    set before = GetWidgetLife(nxm2_u[5])
    call UnitDamageTarget(nxm2_u[6], nxm2_u[5], 100, true, false, ATTACK_TYPE_PIERCE, DAMAGE_TYPE_NORMAL, null)
    call NxLog("NXTEST reinforced defenses: burrow lost " + I2S(R2I(nxm2_loss1)) + " to a 100 pierce hit before Rorb, " + I2S(R2I(before - GetWidgetLife(nxm2_u[5]))) + " after (expect less after)")
    call TimerStart(CreateTimer(), 4.0, false, function nxm2_p1check)
endfunction

function nxm2_main takes nothing returns nothing
    local location l = GetCameraTargetPositionLoc()
    set nxm2_x = GetLocationX(l)
    set nxm2_y = GetLocationY(l)
    call RemoveLocation(l)
    call NxLog("NXTEST merge test at " + R2S(nxm2_x) + "," + R2S(nxm2_y))
    call nxm2_p1()
endfunction
