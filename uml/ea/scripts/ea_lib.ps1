# Helpers over Enterprise Architect's COM automation interface.
$ErrorActionPreference = 'Stop'

function Open-EaModel([string]$path) {
    $r = New-Object -ComObject EA.Repository
    if (-not (Test-Path $path)) {
        if (-not $r.CreateModel(0, $path, 0)) { throw "CreateModel failed: $path" }
    }
    if (-not $r.OpenFile($path)) { throw "OpenFile failed: $path" }
    return $r
}

function Get-OrAddPackage($parent, [string]$name) {
    $parent.Packages.Refresh()
    foreach ($p in $parent.Packages) { if ($p.Name -eq $name) { return $p } }
    $p = $parent.Packages.AddNew($name, "")
    $p.Update() | Out-Null
    $parent.Packages.Refresh()
    return $p
}

function Clear-Package($pkg) {
    # Deletes every element, diagram and sub-package so a builder can run again.
    for ($i = $pkg.Diagrams.Count - 1; $i -ge 0; $i--) { $pkg.Diagrams.DeleteAt($i, $false) }
    for ($i = $pkg.Elements.Count - 1; $i -ge 0; $i--) { $pkg.Elements.DeleteAt($i, $false) }
    for ($i = $pkg.Packages.Count - 1; $i -ge 0; $i--) { $pkg.Packages.DeleteAt($i, $false) }
    $pkg.Update() | Out-Null
    $pkg.Diagrams.Refresh(); $pkg.Elements.Refresh(); $pkg.Packages.Refresh()
}

function Add-Element($pkg, [string]$name, [string]$type, [string]$stereotype = "", [string]$notes = "") {
    $e = $pkg.Elements.AddNew($name, $type)
    if ($stereotype) { $e.Stereotype = $stereotype }
    if ($notes) { $e.Notes = $notes }
    $e.Update() | Out-Null
    $pkg.Elements.Refresh()
    return $e
}

function Add-Attr($el, [string]$name, [string]$type = "", [string]$vis = "Public", [bool]$static = $false, [string]$default = "") {
    $a = $el.Attributes.AddNew($name, $type)
    $a.Visibility = $vis
    $a.IsStatic = $static
    if ($default) { $a.Default = $default }
    $a.Update() | Out-Null
    $el.Attributes.Refresh()
    return $a
}

function Add-Literal($el, [string]$name) {
    $a = $el.Attributes.AddNew($name, "")
    $a.Stereotype = "enum"
    $a.Update() | Out-Null
    $el.Attributes.Refresh()
}

# $params: array of "name:type" strings.
function Add-Op($el, [string]$name, [string]$returnType = "void", [string[]]$params = @(), [string]$vis = "Public", [bool]$static = $false, [bool]$abstract = $false) {
    $m = $el.Methods.AddNew($name, $returnType)
    $m.Visibility = $vis
    $m.IsStatic = $static
    $m.Abstract = $abstract
    $m.Update() | Out-Null
    $pos = 0
    foreach ($p in $params) {
        $parts = $p.Split(':', 2)
        $pp = $m.Parameters.AddNew($parts[0].Trim(), $(if ($parts.Count -gt 1) { $parts[1].Trim() } else { "" }))
        $pp.Position = $pos; $pos++
        $pp.Update() | Out-Null
    }
    $m.Parameters.Refresh()
    $el.Methods.Refresh()
    return $m
}

function Add-Link($src, $dst, [string]$type, [string]$stereotype = "", [string]$name = "", [string]$srcCard = "", [string]$dstCard = "", [int]$srcAggregation = 0, [bool]$directed = $true) {
    $c = $src.Connectors.AddNew($name, $type)
    $c.SupplierID = $dst.ElementID
    if ($stereotype) { $c.Stereotype = $stereotype }
    if ($type -eq "UseCase") {
        $c.Subtype = $(if ($stereotype -eq "include") { "Includes" } else { "Extends" })
        $c.Direction = "Source -> Destination"
    }
    if ($srcCard) { $c.ClientEnd.Cardinality = $srcCard }
    if ($dstCard) { $c.SupplierEnd.Cardinality = $dstCard }
    if ($srcAggregation) { $c.ClientEnd.Aggregation = $srcAggregation }
    if ($type -in @("Association", "Aggregation")) {
        if ($directed) { $c.Direction = "Source -> Destination"; $c.SupplierEnd.Navigable = "Navigable" }
        else { $c.Direction = "Unspecified" }
    }
    $c.Update() | Out-Null
    $src.Connectors.Refresh()
    return $c
}

function Add-Diagram($pkg, [string]$name, [string]$type) {
    $d = $pkg.Diagrams.AddNew($name, $type)
    $d.Update() | Out-Null
    $pkg.Diagrams.Refresh()
    return $d
}

function Place($diagram, $el, [int]$l, [int]$t, [int]$w = 0, [int]$h = 0) {
    $pos = if ($w -gt 0) { "l=$l;r=$($l + $w);t=$t;b=$($t + $h);" } else { "l=$l;t=$t;" }
    $o = $diagram.DiagramObjects.AddNew($pos, "")
    $o.ElementID = $el.ElementID
    $o.Update() | Out-Null
    $diagram.DiagramObjects.Refresh()
    return $o
}

function Export-DiagramPng($r, $diagram, [string]$file) {
    $r.ReloadDiagram($diagram.DiagramID)
    $null = $r.GetProjectInterface().PutDiagramImageToFile($diagram.DiagramGUID, $file, 1)
}

function Invoke-Layout($r, $diagram) {
    # lsDiagramDefault=0; layer spacing / column spacing.
    $null = $r.GetProjectInterface().LayoutDiagramEx($diagram.DiagramGUID, 0, 4, 30, 30, $false)
}

function Get-ElementSize($el) {
    # Approximates EA's default rendering (Calibri 9): 6.3 px per char, 15 px per line.
    $lines = @($el.Name, ("«" + $el.Stereotype + "»"))
    $attrs = 0; $ops = 0
    foreach ($a in $el.Attributes) { $attrs++; $lines += "+ $($a.Name): $($a.Type) = $($a.Default) {readOnly}" }
    foreach ($m in $el.Methods) {
        $ops++
        $ps = @(); foreach ($p in $m.Parameters) { $ps += $p.Type }
        $lines += "+ $($m.Name)($($ps -join ', ')): $($m.ReturnType)"
    }
    $longest = ($lines | Measure-Object -Property Length -Maximum).Maximum
    $w = [Math]::Max(130, [int]($longest * 6.3) + 30)
    $h = 46 + $(if ($el.Stereotype) { 14 } else { 0 }) + 15 * $attrs + 15 * $ops + $(if ($attrs) { 8 } else { 0 }) + $(if ($ops) { 8 } else { 0 })
    return @($w, [Math]::Max(60, $h))
}

# Places columns of elements; $columns is an array of arrays of elements. Returns nothing.
function Place-Columns($diagram, $columns, [int]$x0 = 20, [int]$y0 = 20, [int]$gapX = 50, [int]$gapY = 40) {
    $x = $x0
    foreach ($col in $columns) {
        $y = $y0; $maxW = 0
        foreach ($el in $col) {
            if ($el.Type -eq "Note") { $s = @(250, 120) } else { $s = Get-ElementSize $el }
            $null = Place $diagram $el $x $y $s[0] $s[1]
            $y += $s[1] + $gapY
            if ($s[0] -gt $maxW) { $maxW = $s[0] }
        }
        $x += $maxW + $gapX
    }
}
