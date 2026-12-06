param([string]$ModelPath, [string]$OutDir)
. "$PSScriptRoot\ea_lib.ps1"

# id|kind|lane|col|row|text     kind: start, final, action, decision, merge
$nodes = @'
start|start|User|0|0|
open|action|User|0|1|Open the app
showId|action|App|2|2|Show identification screen
type|action|User|0|3|Type the identifier (filled in if this phone is linked)
confirm|action|User|0|4|Confirm identity with BiometricPrompt (fingerprint or screen lock)
verified|decision|App|2|5|Identity verified?
cancel|action|App|0|6|Show "Identity check cancelled"
login|action|App|2|6|Send POST /auth/login with the identifier
resp|decision|App|2|7|System response?
unknown|action|App|1|8|Show "The system does not recognize this identifier"
noconn|action|App|2|8|Show "Could not connect to the system"
link|action|App|3|8|Link this phone to the identifier
keep|action|App|3|9|Keep MobileSession in memory
select|action|User|0|10|Select door (exterior or interior)
poll|action|App|2|11|Query GET /presence?door=EXTERIOR|INTERIOR every 1 s
pres|decision|App|2|12|Presence on the PIR of the selected door?
enable|action|App|2|13|Enable "Request access"
tap|action|User|0|14|Tap "Request access"
stop|action|App|2|15|Stop PIR polling and generate the request UUID
send|action|App|2|16|Send POST /access/mobile with sessionToken, door and requestId
decide|action|Server|0|17|Decide permission (user and door)
answer|decision|App|2|18|Answer?
noperm|action|App|0|19|Show "You do not have permission for this door"
notrec|action|App|1|19|Show "The system could not identify you"
waiting|action|App|2|19|Show "Access authorized, waiting for the door"
techfail|action|App|3|19|Show controlled technical failure
expired|action|App|4|19|Clear session and show "Your session expired"
endExpired|final|App|4|20|
order|action|Server|0|20|Send the open order to the door node (command long-poll)
check|action|Node|0|21|Check interlock and presence; open the door or block it
ack|action|Node|0|22|Ack with the physical outcome
query|action|App|2|23|Query GET /access/mobile/{requestId} with the same UUID
still|decision|App|2|24|Still "authorized" and less than 30 s?
result|decision|App|2|25|Result?
opened|action|App|0|26|Show "Door opened"
interlock|action|App|1|26|Show "The other airlock door is open" or "The airlock is in alarm"
nopres|action|App|2|26|Show "Nobody in front of the door"
failed|action|App|3|26|Show "You had permission, but the door could not open"
unconf|action|App|4|26|Show "The door has not confirmed the opening"
askCheck|decision|User|0|27|Check status?
recheck|action|App|4|28|Check again with the same UUID (never duplicates the access)
done|merge|App|2|29|
wait|action|App|2|30|Wait a few seconds or "Back to start"
clear|action|App|2|31|Cancel polling and clear AccessUiState
logout|action|App|2|32|Log out with POST /auth/logout
idle|action|App|2|33|Return to idle state (identification)
end|final|App|2|34|
'@ -split "`r?`n" | Where-Object { $_ }

# from|to|guard
$flows = @'
start|open|
open|showId|
showId|type|
type|confirm|
confirm|verified|
verified|cancel|no / cancelled
verified|login|yes
cancel|showId|
login|resp|
resp|unknown|401 unknown / inactive
resp|noconn|IOException / 503
resp|link|200 with sessionToken
unknown|showId|
noconn|showId|
link|keep|
keep|select|
select|poll|
poll|pres|
pres|poll|no / 429 / 503
pres|enable|yes
enable|tap|
tap|stop|
stop|send|
send|decide|
decide|answer|
answer|noperm|no permission
answer|notrec|not recognized
answer|waiting|authorized
answer|techfail|system error / 400 / 503 / IOException
answer|expired|401
expired|endExpired|
waiting|order|
order|check|
check|ack|
ack|query|
query|still|
still|query|yes
still|result|no
result|opened|door opened
result|interlock|interlock blocked / alarm active
result|nopres|no presence
result|failed|opening failed
result|unconf|30 s without the node / 404 / 503
unconf|askCheck|
askCheck|recheck|yes
askCheck|done|no
recheck|query|
noperm|done|
notrec|done|
techfail|done|
opened|done|
interlock|done|
nopres|done|
failed|done|
done|wait|
wait|clear|
clear|logout|
logout|idle|
idle|end|
'@ -split "`r?`n" | Where-Object { $_ }

$r = Open-EaModel $ModelPath
try {
    $r.Models.Refresh()
    $root = $null
    foreach ($m in $r.Models) { if ($m.Name -eq "Proyecto Final CASE - Control de acceso") { $root = $m } }
    $p04 = Get-OrAddPackage $root "04 - Aplicación móvil y UML"
    $pkg = Get-OrAddPackage $p04 "C9 - Activity"
    Clear-Package $pkg

    $lanes = [ordered]@{ User = @("User", 20, 250); App = @("Mobile app", 270, 900); Server = @("Central server (Team 3)", 1170, 250); Node = @("Door node (Teams 2 and 1)", 1420, 250) }
    $colW = 180; $rowH = 82; $top = 40
    $rows = 0; foreach ($n in $nodes) { $rw = [int]$n.Split('|')[4]; if ($rw -gt $rows) { $rows = $rw } }
    $height = $top + ($rows + 1) * $rowH + 40

    $dg = Add-Diagram $pkg "C9 - Activity: full access operation" "Activity"
    foreach ($k in $lanes.Keys) {
        $lp = Add-Element $pkg $lanes[$k][0] "ActivityPartition"
        $null = Place $dg $lp $lanes[$k][1] 20 $lanes[$k][2] $height
    }

    $N = @{}
    foreach ($line in $nodes) {
        $f = $line.Split('|', 6)
        $id = $f[0]; $kind = $f[1]; $lane = $lanes[$f[2]]; $col = [int]$f[3]; $row = [int]$f[4]; $text = $f[5]
        $cx = $(if ($f[2] -eq "App") { $lane[1] + 90 + $col * $colW } else { $lane[1] + [int]($lane[2] / 2) })
        $cy = $top + $row * $rowH + 50
        switch ($kind) {
            "start" { $e = Add-Element $pkg "Start" "StateNode"; $e.Subtype = 100; $e.Update() | Out-Null; $w = 26; $h = 26 }
            "final" { $e = Add-Element $pkg "End" "StateNode"; $e.Subtype = 101; $e.Update() | Out-Null; $w = 26; $h = 26 }
            "decision" { $e = Add-Element $pkg $text "Decision"; $w = 40; $h = 40 }
            "merge" { $e = Add-Element $pkg "" "MergeNode"; $w = 40; $h = 40 }
            default { $e = Add-Element $pkg $text "Action"; $w = 165; $h = 56 }
        }
        $null = Place $dg $e ([int]($cx - $w / 2)) ([int]($cy - $h / 2)) $w $h
        $N[$id] = $e
    }
    foreach ($line in $flows) {
        $f = $line.Split('|')
        $c = $N[$f[0]].Connectors.AddNew("", "ControlFlow")
        $c.SupplierID = $N[$f[1]].ElementID
        if ($f[2]) { $c.TransitionGuard = $f[2] }
        $c.Update() | Out-Null
    }
    $note = Add-Element $pkg "" "Note" "" "The app only shows the system's decision and never confuses a technical failure with access denied. ""authorized"" is not final: the app polls until the node reports the physical outcome."
    $null = Place $dg $note 1690 40 230 120

    Export-DiagramPng $r $dg (Join-Path $OutDir "ea_04_activity.png")
    "ok activity: $($nodes.Count) nodes, $($flows.Count) flows"
}
finally {
    $r.CloseFile()
    $r.Exit()
}
