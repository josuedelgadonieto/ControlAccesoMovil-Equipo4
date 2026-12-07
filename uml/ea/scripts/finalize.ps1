param([string]$ModelPath, [string]$OutDir)
. "$PSScriptRoot\ea_lib.ps1"

$r = Open-EaModel $ModelPath
try {
    # Remove the empty default root that CreateModel adds.
    $r.Models.Refresh()
    for ($i = $r.Models.Count - 1; $i -ge 0; $i--) {
        $m = $r.Models.GetAt($i)
        if ($m.Name -eq "Model" -and $m.Packages.Count -eq 0) { $r.Models.DeleteAt($i, $false) }
    }
    $r.Models.Refresh()
    $root = $null
    foreach ($m in $r.Models) { if ($m.Name -eq "Proyecto Final CASE - Control de acceso") { $root = $m } }
    $p04 = Get-OrAddPackage $root "04 - Aplicación móvil y UML"

    $png = Join-Path $OutDir "png"
    New-Item -ItemType Directory -Force $png | Out-Null
    $names = @{ "C7 - Use cases" = "01_use_cases"; "C8 - Classes" = "02_class_diagram"; "C9 - Sequence" = "03_sequence_diagram"; "C9 - Activity" = "04_activity_diagram" }
    foreach ($p in $p04.Packages) {
        foreach ($d in $p.Diagrams) {
            if ($names.ContainsKey($p.Name)) { Export-DiagramPng $r $d (Join-Path $png "$($names[$p.Name]).png") }
        }
    }

    $pi = $r.GetProjectInterface()
    $xmi = Join-Path $OutDir "04_mobile_app_and_uml.xml"
    # XMIType 0 = EA default (XMI 2.1 with EA extensions), diagrams included.
    $ok = $pi.ExportPackageXMI($pi.GUIDtoXML($p04.PackageGUID), 0, 1, -1, 1, 0, $xmi)
    "xmi export: $ok"
    foreach ($m in $r.Models) { $m.Name; foreach ($p in $m.Packages) { "  " + $p.Name; foreach ($q in $p.Packages) { "    " + $q.Name + " (" + $q.Diagrams.Count + " diagram)" } } }
}
finally {
    $r.CloseFile()
    $r.Exit()
}
