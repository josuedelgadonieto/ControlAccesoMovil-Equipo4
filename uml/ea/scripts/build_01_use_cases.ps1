param([string]$ModelPath, [string]$OutDir)
. "$PSScriptRoot\ea_lib.ps1"

$r = Open-EaModel $ModelPath
try {
    $r.Models.Refresh()
    $root = $null
    foreach ($m in $r.Models) { if ($m.Name -eq "Proyecto Final CASE - Control de acceso") { $root = $m } }
    if (-not $root) {
        $root = $r.Models.AddNew("Proyecto Final CASE - Control de acceso", "")
        $root.Update() | Out-Null
        $r.Models.Refresh()
    }
    foreach ($n in @("01 - Maqueta e interbloqueo", "02 - Nodos y medios de acceso", "03 - Servidor y datos", "04 - Aplicación móvil y UML", "05 - Integración general")) {
        $null = Get-OrAddPackage $root $n
    }
    $p04 = Get-OrAddPackage $root "04 - Aplicación móvil y UML"
    $p04.Notes = "Team 4 (mobile app and UML). Matches app_movil/ in github.com/josuedelgadonieto/ControlAccesoMovil-Equipo4. PlantUML sources: uml/."
    $p04.Update() | Out-Null

    $pkg = Get-OrAddPackage $p04 "C7 - Use cases"
    Clear-Package $pkg

    $user = Add-Element $pkg "Registered user" "Actor"
    $sys = Add-Element $pkg "Access system (central server and door node)" "Actor" "system"
    $bio = Add-Element $pkg "Android biometric service" "Actor" "system"
    $boundary = Add-Element $pkg "Mobile access control app" "Boundary"

    $uc = [ordered]@{}
    $defs = @(
        @("login", "Log in with the identifier", ""),
        @("verify", "Verify identity on the phone (fingerprint or screen lock)", "new"),
        @("link", "Link this phone", ""),
        @("conn", "Use secure connection", ""),
        @("door", "Select door (exterior / interior)", "new"),
        @("pir", "Check PIR presence at the door", "new"),
        @("request", "Request access", ""),
        @("follow", "Follow the request", "new"),
        @("result", "View access result", ""),
        @("failure", "View technical failure", ""),
        @("unconfirmed", "View unconfirmed opening", "new"),
        @("blocked", "View blocked door (interlock / no presence / opening failed)", "new"),
        @("idle", "Return to idle state", "")
    )
    foreach ($d in $defs) { $uc[$d[0]] = Add-Element $pkg $d[1] "UseCase" $d[2] }

    # Associations with actors
    foreach ($k in @("login", "door", "request", "result")) { $null = Add-Link $user $uc[$k] "Association" -directed $false }
    foreach ($k in @("login", "pir", "request", "follow")) { $null = Add-Link $uc[$k] $sys "Association" -directed $false }
    $null = Add-Link $uc["verify"] $bio "Association" -directed $false

    # include / extend (UML: include points to the included case, extend points to the extended case)
    $inc = @(@("login", "verify"), @("login", "conn"), @("request", "door"), @("request", "pir"), @("request", "follow"), @("request", "conn"), @("follow", "result"), @("result", "idle"))
    foreach ($i in $inc) { $null = Add-Link $uc[$i[0]] $uc[$i[1]] "UseCase" "include" }
    $ext = @(@("link", "login"), @("failure", "result"), @("unconfirmed", "result"), @("blocked", "result"))
    foreach ($e in $ext) { $null = Add-Link $uc[$e[0]] $uc[$e[1]] "UseCase" "extend" }

    $n1 = Add-Element $pkg "" "Note" "" "The app does not decide permissions or drive motors. The central server (Team 3) checks the user and the door: no permission, not recognized or system error end there. ""authorized"" is not final: the server orders the door node to open and the node reports the physical result: door opened, interlock blocked (the other door is open or the airlock is in alarm), no presence or opening failed."
    $n2 = Add-Element $pkg "" "Note" "" "Without presence on the PIR of the selected door, ""Request access"" stays disabled. There is one PIR inside the airlock, so both doors report the same value."
    $n3 = Add-Element $pkg "" "Note" "" "The server trusts the identifier of a user already verified on the phone. Nothing of the check leaves the phone."
    $n4 = Add-Element $pkg "" "Note" "" "The node did not report in 30 s: the user can check the same request again."
    $null = Add-Link $n1 $uc["request"] "NoteLink"
    $null = Add-Link $n2 $uc["pir"] "NoteLink"
    $null = Add-Link $n3 $uc["verify"] "NoteLink"
    $null = Add-Link $n4 $uc["unconfirmed"] "NoteLink"

    $dg = Add-Diagram $pkg "C7 - Use cases" "Use Case"
    $null = Place $dg $boundary 230 20 560 930
    $null = Place $dg $user 60 430 50 90
    $null = Place $dg $sys 930 520 50 90
    $null = Place $dg $bio 930 110 50 90

    $w = 190; $h = 70
    $null = Place $dg $uc["verify"] 560 110 $w $h
    $null = Place $dg $uc["login"] 280 110 $w $h
    $null = Place $dg $uc["link"] 280 230 $w $h
    $null = Place $dg $uc["conn"] 560 230 $w $h
    $null = Place $dg $uc["door"] 280 340 $w $h
    $null = Place $dg $uc["pir"] 560 340 $w $h
    $null = Place $dg $uc["request"] 280 450 $w $h
    $null = Place $dg $uc["follow"] 560 450 $w $h
    $null = Place $dg $uc["result"] 420 580 $w $h
    $null = Place $dg $uc["idle"] 560 700 $w $h
    $null = Place $dg $uc["failure"] 260 700 $w $h
    $null = Place $dg $uc["unconfirmed"] 260 810 $w $h
    $null = Place $dg $uc["blocked"] 520 810 230 80

    $null = Place $dg $n3 830 230 240 80
    $null = Place $dg $n2 830 340 240 90
    $null = Place $dg $n1 830 640 260 170
    $null = Place $dg $n4 10 850 200 80

    Export-DiagramPng $r $dg (Join-Path $OutDir "ea_01_use_cases.png")
    "ok use cases: $($pkg.Elements.Count) elements"
}
finally {
    $r.CloseFile()
    $r.Exit()
}
