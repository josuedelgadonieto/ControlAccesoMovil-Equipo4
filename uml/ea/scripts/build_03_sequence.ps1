param([string]$ModelPath, [string]$OutDir)
. "$PSScriptRoot\ea_lib.ps1"

function Find-Element($pkg, [string]$name) {
    foreach ($e in $pkg.Elements) { if ($e.Name -eq $name) { return $e } }
    foreach ($p in $pkg.Packages) { $f = Find-Element $p $name; if ($f) { return $f } }
    return $null
}

# Steps: msg|src|dst|text  ret|src|dst|text  alt|guard  else|guard  loop|guard  opt|guard  end  section|title
$steps = @'
section|Identification (C2)
msg|User|Ident|types the identifier (or the one linked to this phone)
msg|Ident|VM|logIn(identifier, verifyUser)
msg|VM|Ident|verifyUser()
msg|Ident|User|BiometricPrompt
alt|fingerprint or screen lock verified
ret|User|Ident|fingerprint or PIN / pattern
ret|Ident|VM|true
msg|VM|Repo|logIn(identifier)
msg|Repo|Api|login({ identifier })
msg|Api|Server|POST /auth/login
alt|active user
ret|Server|Api|200 { sessionToken }
ret|Repo|VM|Success(MobileSession)
msg|VM|Req|screen = REQUEST
else|unknown or inactive user (401)
ret|Server|Api|401 { detail }
ret|Repo|VM|InvalidSession
msg|VM|Ident|"The system does not recognize this identifier"
else|no connection or service unavailable (IOException / 503)
ret|Repo|VM|TechnicalFailure
msg|VM|Ident|"Could not connect to the system"
end
else|cancelled
ret|Ident|VM|false
msg|VM|Ident|"Identity check cancelled"
end
section|Door selection and PIR presence (C3)
msg|User|Req|chooses Exterior door or Interior door
msg|Req|VM|selectDoor(door)
loop|every 1 s while screen = REQUEST
msg|VM|Repo|getPresence(door)
msg|Repo|Api|getPresence(EXTERIOR | INTERIOR)
msg|Api|Server|GET /presence?door={door}
ret|Server|Api|200 { door, present } (false after 5 s without node reports)
ret|Repo|VM|Success(PresenceState) / RateLimited / TechnicalFailure
msg|VM|Req|canRequestAccess = presence is Active
end
section|Access request (C4)
msg|User|Req|"Request access"
msg|Req|VM|requestAccess()
msg|VM|VM|stops PIR polling; requestId = new UUID; screen = RESULT
msg|VM|Repo|sendRequest(session, requestId, door)
msg|Repo|Api|requestAccess({ sessionToken, door, requestId })
msg|Api|Server|POST /access/mobile
msg|Server|Server|decides permission (user and door)
alt|authorized
ret|Server|Api|200 { requestId, door, result: authorized }
ret|Repo|VM|Success(AccessRequest, PENDING)
msg|VM|Res|"Access authorized. Waiting for the door to open…"
msg|Server|Node|open order (command long-poll)
msg|Node|Node|checks interlock and presence; opens or blocks the door
ret|Node|Server|ack: door opened / interlock blocked / alarm active / no presence / opening failed
loop|every 1 s until a physical result or 30 s
msg|VM|Repo|getRequestStatus(requestId, door)
msg|Repo|Api|getAccessStatus(requestId)
msg|Api|Server|GET /access/mobile/{requestId}
ret|Server|Api|200 { result: authorized | physical result }
ret|Repo|VM|Success(AccessRequest)
end
else|no permission / not recognized / system error
ret|Server|Api|200 { requestId, door, result }
ret|Repo|VM|Success(AccessRequest, COMPLETED)
else|session expired (401)
ret|Server|Api|401
ret|Repo|VM|InvalidSession
msg|VM|Ident|screen = IDENTIFICATION
end
section|Result (C5)
alt|door opened
msg|VM|Res|finalResult = DOOR_OPENED
msg|Res|User|"Door opened. You may enter."
else|no permission / not recognized
msg|VM|Res|finalResult = NO_PERMISSION / NOT_RECOGNIZED
msg|Res|User|shows the server's decision
else|interlock blocked / alarm active / no presence / opening failed
msg|VM|Res|finalResult = physical result (isPhysicalResult)
msg|Res|User|the user had permission, but the door did not open
else|system error, 404, 503, IOException or 30 s without the node
msg|VM|Res|finalResult = SYSTEM_ERROR, canRetryStatus = true
msg|Res|User|"The door has not confirmed the opening"
opt|the user taps "Check status"
msg|Res|VM|retryRequestStatus()
msg|VM|Repo|getRequestStatus(same requestId, door)
end
end
section|Return to idle state (C5)
msg|Res|VM|returnToIdle() (automatic after a few seconds or "Back to start")
msg|VM|Ident|cancels polling; screen = IDENTIFICATION
msg|VM|Repo|logOut(session)
msg|Repo|Api|logout({ sessionToken })
msg|Api|Server|POST /auth/logout
ret|Server|Api|200 { status: ok }
'@ -split "`r?`n" | Where-Object { $_ }

$r = Open-EaModel $ModelPath
try {
    $r.Models.Refresh()
    $root = $null
    foreach ($m in $r.Models) { if ($m.Name -eq "Proyecto Final CASE - Control de acceso") { $root = $m } }
    $p04 = Get-OrAddPackage $root "04 - Aplicación móvil y UML"
    $classes = Get-OrAddPackage $p04 "C8 - Classes"
    $c7 = Get-OrAddPackage $p04 "C7 - Use cases"
    $pkg = Get-OrAddPackage $p04 "C9 - Sequence"
    Clear-Package $pkg

    $parts = [ordered]@{
        User   = @("User", $null)
        Ident  = @("IdentificationScreen", "IdentificationScreen")
        Req    = @("RequestScreen", "RequestScreen")
        Res    = @("ResultScreen", "ResultScreen")
        VM     = @("AccessViewModel", "AccessViewModel")
        Repo   = @("RemoteAccessRepository", "RemoteAccessRepository")
        Api    = @("ApiService", "ApiService")
        Server = @("Central server (Team 3)", $null)
        Node   = @("Door node (Teams 2 and 1)", $null)
    }
    $L = @{}
    foreach ($k in $parts.Keys) {
        if ($k -eq "User") {
            $L[$k] = Find-Element $c7 "Registered user"
        } else {
            $e = Add-Element $pkg "" "Sequence"
            $cls = if ($parts[$k][1]) { Find-Element $classes $parts[$k][1] } else { $null }
            if ($cls) { $e.ClassifierID = $cls.ElementID; $e.Name = "" } else { $e.Name = $parts[$k][0] }
            $e.Update() | Out-Null
            $L[$k] = $e
        }
    }

    $dg = Add-Diagram $pkg "C9 - Sequence: full access operation" "Sequence"
    $colW = 175; $x0 = 40
    $lifelineX = @{}
    $i = 0
    foreach ($k in $parts.Keys) { $lifelineX[$k] = $x0 + $i * $colW; $i++ }

    # EA lays sequence messages out by order with a fixed pitch and ignores stored Y,
    # so fragments are computed from that layout (measured on the exported image).
    $first = 137.0; $pitch = 34.8; $seq = 1; $k = 0
    function MsgY([int]$n) { return [int]($first + $pitch * $n) }
    $stack = New-Object System.Collections.Stack
    $frames = @(); $sections = @(); $msgs = @()
    foreach ($s in $steps) {
        $f = $s.Split('|')
        switch ($f[0]) {
            "section" { $sections += , @($f[1], $k) }
            { $_ -in @("alt", "loop", "opt") } { $stack.Push(@{ kind = $f[0]; ops = @(, @($f[1], $k)); depth = $stack.Count }) }
            "else" { $fr = $stack.Peek(); $fr.ops += , @($f[1], $k) }
            "end" { $fr = $stack.Pop(); $fr.last = $k - 1; $frames += $fr }
            default {
                $c = $L[$f[1]].Connectors.AddNew($f[3], "Sequence")
                $c.SupplierID = $L[$f[2]].ElementID
                $c.SequenceNo = $seq; $seq++
                $c.Update() | Out-Null
                $msgs += , @($c.ConnectorID, (MsgY $k), ($f[0] -eq "ret"))
                $k++
            }
        }
    }
    $bottom = (MsgY $k) + 60
    foreach ($fr in $frames) {
        $fr.top = (MsgY $fr.ops[0][1]) - 24 - 4 * $fr.depth
        $fr.bottom = (MsgY $fr.last) + 14 + 4 * $fr.depth
        $bounds = @()
        for ($j2 = 0; $j2 -lt $fr.ops.Count; $j2++) { $bounds += $(if ($j2 -eq 0) { $fr.top } else { [int]((MsgY ($fr.ops[$j2][1] - 1)) + $pitch / 2) }) }
        $fr.bounds = $bounds
    }
    foreach ($k in $parts.Keys) {
        $o = $dg.DiagramObjects.AddNew("l=$($lifelineX[$k]);r=$($lifelineX[$k] + 130);t=50;b=$bottom;", "")
        $o.ElementID = $L[$k].ElementID
        $o.Update() | Out-Null
    }
    $dg.DiagramObjects.Refresh()

    # Message vertical position and return style live in t_connector.


    $right = $lifelineX["Node"] + 160
    foreach ($fr in $frames) {
        $subtype = @{ alt = 0; opt = 1; loop = 4 }[$fr.kind]
        $fe = Add-Element $pkg "" "InteractionFragment"
        $fe.Subtype = $subtype
        $fe.Update() | Out-Null
        $inset = 8 * $fr.depth
        $o = $dg.DiagramObjects.AddNew("l=$(10 + $inset);r=$($right - $inset);t=$($fr.top);b=$($fr.bottom);", "")
        $o.ElementID = $fe.ElementID
        $o.Update() | Out-Null
        # Operands: guard and height of each one.
        for ($j = 0; $j -lt $fr.ops.Count; $j++) {
            $start = $fr.bounds[$j]
            $end = if ($j + 1 -lt $fr.ops.Count) { $fr.bounds[$j + 1] } else { $fr.bottom }
            $part = $fe.Partitions.AddNew($fr.ops[$j][0], "")
            $part.Size = $end - $start
            $fe.Update() | Out-Null
        }
        $fe.Partitions.Refresh()
    }
    foreach ($sc in $sections) {
        $n = Add-Element $pkg "" "Note" "" $sc[0]
        $o = $dg.DiagramObjects.AddNew("l=$($right + 10);r=$($right + 230);t=$((MsgY $sc[1]) - 10);b=$((MsgY $sc[1]) + 18);", "")
        $o.ElementID = $n.ElementID
        $o.Update() | Out-Null
    }
    $dg.Update() | Out-Null
    ($msgs | Where-Object { $_[2] } | ForEach-Object { $_[0] }) -join "," | Set-Content (Join-Path $OutDir "sequence_returns.txt")

    Export-DiagramPng $r $dg (Join-Path $OutDir "ea_03_sequence.png")
    "ok sequence: $($msgs.Count) messages, $($frames.Count) fragments"
}
finally {
    $r.CloseFile()
    $r.Exit()
}
