#!/usr/bin/env python3
from pathlib import Path
import re
root=Path(__file__).resolve().parents[2]
def r(rel): return (root/rel).read_text(encoding='utf-8')
bootstrap=r('src/main/java/com/bossmystrix/hydra/HydraBootstrap.java')
combat=r('src/main/java/com/bossmystrix/hydra/combat/HydraCombatController.java')
screen=r('src/client/java/com/bossmystrix/hydra/client/screen/HydraControlScreen.java')
shake=r('src/client/java/com/bossmystrix/hydra/client/CameraShakeManager.java')
checks={
 'revision R22':'HYDRA_PORT_REVISION = "R22"' in bootstrap,
 'panel compact width':'PANEL_WIDTH = 220' in screen,
 'panel bottom anchored':'this.height - PANEL_HEIGHT - PANEL_BOTTOM_MARGIN' in screen and 'PANEL_BOTTOM_MARGIN = 24' in screen,
 'panel blur removed':'renderBackground(graphics' not in screen,
 'all R21 controls retained':all(x in screen for x in ('ROAR','GROUND_ATTACK','SUMMON_WAVE','LEAP_LEFT','LEAP_RIGHT','STOMP_LEFT','STOMP_RIGHT','TAIL_LEFT','TAIL_RIGHT','FLAME_HEAD_1','FLAME_HEAD_4','TOGGLE_AI','HEAL_25','KILL_SUMMONS','TARGET_NEXT','RESET_ACTIONS')),
 'spot setup delay 10':'SPOT_ANIMATION_DELAY_TICKS = 10' in combat,
 'roar local start 25 ticks':'ROAR_LOCAL_START_TICKS = 25' in combat,
 'roar local end 45 ticks':'ROAR_LOCAL_END_TICKS = 45' in combat,
 'roar duration derived':'ROAR_DISRUPTION_DURATION_TICKS = ROAR_LOCAL_END_TICKS - ROAR_LOCAL_START_TICKS' in combat,
 'inventory pulses every 4 ticks':'ROAR_INVENTORY_SHUFFLE_INTERVAL_TICKS = 4' in combat,
 'inventory repeatedly shuffled':re.search(r'elapsed % ROAR_INVENTORY_SHUFFLE_INTERVAL_TICKS.*?shuffleMainInventory\(player\)',combat,re.S) is not None,
 'roar packet starts at authored window':'beginRoarDisruption(level)' in combat and 'ServerPlayNetworking.send(player, HydraRoarPayload.INSTANCE)' in combat,
 'sound starts with disruption':'beginRoarDisruption' in combat and 'spot_roar_blockbench_window' in combat,
 '20 camera pitch samples':len(re.findall(r'[- ]\d+\.\d+f', re.search(r'ROAR_PITCH = \{(.*?)\};',shake,re.S).group(1)))==20,
 '20 camera yaw samples':len(re.findall(r'[- ]\d+\.\d+f', re.search(r'ROAR_YAW = \{(.*?)\};',shake,re.S).group(1)))==20,
 'admin reset cancels roar timers':'roarDisruptionDelay = 0;' in combat and 'roarDisruptionTicks = 0;' in combat,
}
failed=[]
for name,ok in checks.items():
 print(('PASS' if ok else 'FAIL')+' - '+name)
 if not ok: failed.append(name)
if failed: raise SystemExit('FAILED: '+', '.join(failed))
print(f'PASS: R22 compact-panel/roar contract validated ({len(checks)} checks).')
