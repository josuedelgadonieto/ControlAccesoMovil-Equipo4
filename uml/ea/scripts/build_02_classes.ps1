param([string]$ModelPath, [string]$OutDir)
. "$PSScriptRoot\ea_lib.ps1"

$r = Open-EaModel $ModelPath
try {
    $r.Models.Refresh()
    $root = $null
    foreach ($m in $r.Models) { if ($m.Name -eq "Proyecto Final CASE - Control de acceso") { $root = $m } }
    $p04 = Get-OrAddPackage $root "04 - Aplicación móvil y UML"
    $top = Get-OrAddPackage $p04 "C8 - Classes"
    Clear-Package $top
    $top.Notes = "Package com.controlacceso.appmovil (app_movil/app/src/main/java). One EA package per Kotlin package."
    $top.Update() | Out-Null
    $dom = Get-OrAddPackage $top "domain"
    $ui = Get-OrAddPackage $top "ui"
    $dat = Get-OrAddPackage $top "data"
    $nav = Get-OrAddPackage $top "navigation"

    $Els = @{}

    # ---------------- domain ----------------
    $e = Add-Element $dom "AccessDoor" "Enumeration"; $Els.AccessDoor = $e
    Add-Literal $e "EXTERIOR"; Add-Literal $e "INTERIOR"
    $null = Add-Attr $e "apiCode" "String"; $null = Add-Attr $e "labelRes" "Int"
    $null = Add-Op $e "fromCode" "AccessDoor?" @("code:String?") -static $true

    $e = Add-Element $dom "IdentifiedUser" "Class" "data"; $Els.IdentifiedUser = $e
    $null = Add-Attr $e "identifier" "String"

    $e = Add-Element $dom "MobileSession" "Class" "data"; $Els.MobileSession = $e
    $null = Add-Attr $e "token" "String"; $null = Add-Attr $e "user" "IdentifiedUser?"

    $e = Add-Element $dom "PresenceState" "Class" "sealed"; $e.Abstract = "1"; $e.Update() | Out-Null; $Els.PresenceState = $e
    $null = Add-Attr $e "door" "AccessDoor"
    $null = Add-Op $e "allowsAccessRequest" "Boolean"
    $Els.PresActive = Add-Element $dom "PresenceState.Active" "Class" "data"
    $Els.PresInactive = Add-Element $dom "PresenceState.Inactive" "Class" "data"
    $e = Add-Element $dom "PresenceState.Unknown" "Class" "data"; $Els.PresUnknown = $e
    $null = Add-Attr $e "reason" "String"

    $e = Add-Element $dom "RequestStatus" "Enumeration"; $Els.RequestStatus = $e
    Add-Literal $e "PENDING"; Add-Literal $e "COMPLETED"

    $e = Add-Element $dom "AccessResult" "Enumeration"; $Els.AccessResult = $e
    foreach ($l in @("DOOR_OPENED", "NO_PERMISSION", "NOT_RECOGNIZED", "SYSTEM_ERROR", "INTERLOCK_BLOCKED", "ALARM_ACTIVE", "NO_PRESENCE", "OPENING_FAILED")) { Add-Literal $e $l }
    $null = Add-Attr $e "apiCode" "String"; $null = Add-Attr $e "messageRes" "Int"; $null = Add-Attr $e "isPhysicalResult" "Boolean"
    $a = Add-Attr $e "AUTHORIZED_CODE" "String" "Public" $true '"authorized"'; $a.IsConst = $true; $a.Update() | Out-Null
    $null = Add-Op $e "fromCode" "AccessResult?" @("code:String?") -static $true

    $e = Add-Element $dom "AccessRequest" "Class" "data"; $Els.AccessRequest = $e
    $null = Add-Attr $e "id" "UUID"; $null = Add-Attr $e "door" "AccessDoor"
    $null = Add-Attr $e "status" "RequestStatus" -default "PENDING"; $null = Add-Attr $e "result" "AccessResult?" -default "null"
    $null = Add-Op $e "isFinished" "Boolean"
    $null = Add-Op $e "withUpdate" "AccessRequest" @("newStatus:RequestStatus", "newResult:AccessResult?")

    $e = Add-Element $dom "OperationResult<T>" "Class" "sealed"; $e.Abstract = "1"; $e.Update() | Out-Null; $Els.OperationResult = $e
    $e = Add-Element $dom "Success<T>" "Class" "data"; $Els.OpSuccess = $e; $null = Add-Attr $e "data" "T"
    $e = Add-Element $dom "InvalidSession" "Class" "data"; $Els.OpInvalid = $e; $null = Add-Attr $e "message" "String"
    $e = Add-Element $dom "ControlledRejection" "Class" "data"; $Els.OpRejection = $e; $null = Add-Attr $e "httpCode" "Int"; $null = Add-Attr $e "message" "String"
    $e = Add-Element $dom "RateLimited" "Class" "data"; $Els.OpRate = $e; $null = Add-Attr $e "retryAfterSeconds" "Long"
    $e = Add-Element $dom "TechnicalFailure" "Class" "data"; $Els.OpFailure = $e; $null = Add-Attr $e "message" "String"; $null = Add-Attr $e "retryable" "Boolean" -default "false"

    $e = Add-Element $dom "AccessRepository" "Interface"; $Els.AccessRepository = $e
    $null = Add-Op $e "logIn" "OperationResult<MobileSession>" @("identifier:String") -abstract $true
    $null = Add-Op $e "logOut" "OperationResult<Unit>" @("session:MobileSession") -abstract $true
    $null = Add-Op $e "getPresence" "OperationResult<PresenceState>" @("door:AccessDoor") -abstract $true
    $null = Add-Op $e "sendRequest" "OperationResult<AccessRequest>" @("session:MobileSession", "requestId:UUID", "door:AccessDoor") -abstract $true
    $null = Add-Op $e "getRequestStatus" "OperationResult<AccessRequest>" @("requestId:UUID", "door:AccessDoor") -abstract $true

    # ---------------- ui ----------------
    $e = Add-Element $ui "AccessScreen" "Enumeration"; $Els.AccessScreen = $e
    foreach ($l in @("IDENTIFICATION", "REQUEST", "RESULT")) { Add-Literal $e $l }

    $e = Add-Element $ui "AccessUiState" "Class" "data"; $Els.AccessUiState = $e
    foreach ($p in @(@("screen", "AccessScreen"), @("session", "MobileSession?"), @("selectedDoor", "AccessDoor"), @("presence", "PresenceState?"), @("isProcessing", "Boolean"), @("request", "AccessRequest?"), @("finalResult", "AccessResult?"), @("message", "UiText?"), @("canRetryStatus", "Boolean"), @("canRequestAccess", "Boolean"))) { $null = Add-Attr $e $p[0] $p[1] }

    $e = Add-Element $ui "AccessViewModel" "Class" "ViewModel"; $Els.AccessViewModel = $e
    $null = Add-Attr $e "repository" "AccessRepository" "Private"
    $null = Add-Attr $e "presencePollIntervalMs" "Long" "Private" -default "1000"
    $null = Add-Attr $e "statusPollIntervalMs" "Long" "Private" -default "1000"
    $null = Add-Attr $e "requestTimeoutMs" "Long" "Private" -default "30000"
    $null = Add-Attr $e "generateRequestId" "() -> UUID" "Private"
    $null = Add-Attr $e "presenceJob" "Job?" "Private"; $null = Add-Attr $e "requestJob" "Job?" "Private"
    $null = Add-Attr $e "uiState" "StateFlow<AccessUiState>"
    $null = Add-Op $e "logIn" "void" @("identifier:String", "verifyUser:suspend () -> Boolean")
    $null = Add-Op $e "selectDoor" "void" @("door:AccessDoor")
    $null = Add-Op $e "requestAccess"; $null = Add-Op $e "retryRequestStatus"; $null = Add-Op $e "returnToIdle"
    $null = Add-Op $e "handleLogInResult" "void" @("result:OperationResult<MobileSession>") "Private"
    $null = Add-Op $e "startPresencePolling" "void" @() "Private"
    $null = Add-Op $e "followRequest" "void" @("request:AccessRequest") "Private"
    $null = Add-Op $e "finish" "void" @("request:AccessRequest") "Private"
    $null = Add-Op $e "technicalFailure" "void" @("message:UiText", "retry:Boolean") "Private"
    $null = Add-Op $e "sessionExpired" "void" @() "Private"
    $null = Add-Op $e "stopJobs" "void" @() "Private"
    $null = Add-Op $e "factory" "ViewModelProvider.Factory" @("repository:AccessRepository") -static $true

    $e = Add-Element $ui "UiText" "Interface" "sealed"; $Els.UiText = $e
    $null = Add-Op $e "resolve" "String" @("context:Context")
    $null = Add-Op $e "of" "UiText" @("resId:Int", "args:vararg Any") -static $true
    $e = Add-Element $ui "UiText.Resource" "Class" "data"; $Els.UiResource = $e; $null = Add-Attr $e "resId" "Int"; $null = Add-Attr $e "args" "List<Any>"
    $e = Add-Element $ui "UiText.Plain" "Class" "data"; $Els.UiPlain = $e; $null = Add-Attr $e "text" "String"

    $e = Add-Element $ui "IdentificationScreen" "Class" "Composable"; $Els.Ident = $e
    foreach ($p in @(@("isProcessing", "Boolean"), @("message", "UiText?"), @("biometrics", "DeviceBiometrics"), @("serverAddress", "String"), @("onChangeServer", "(text) -> Boolean"), @("onLogIn", "(identifier, verifyUser) -> Unit"))) { $null = Add-Attr $e $p[0] $p[1] }
    $e = Add-Element $ui "RequestScreen" "Class" "Composable"; $Els.Req = $e
    foreach ($p in @(@("selectedDoor", "AccessDoor"), @("presence", "PresenceState?"), @("message", "UiText?"), @("canRequestAccess", "Boolean"), @("isProcessing", "Boolean"), @("onSelectDoor", "(AccessDoor) -> Unit"), @("onRequestAccess", "() -> Unit"), @("onReturnToIdle", "() -> Unit"))) { $null = Add-Attr $e $p[0] $p[1] }
    $e = Add-Element $ui "ResultScreen" "Class" "Composable"; $Els.Res = $e
    foreach ($p in @(@("finalResult", "AccessResult?"), @("message", "UiText?"), @("isProcessing", "Boolean"), @("canRetryStatus", "Boolean"), @("onCheckStatus", "() -> Unit"), @("onReturnToIdle", "() -> Unit"))) { $null = Add-Attr $e $p[0] $p[1] }
    $a = Add-Attr $e "RESULT_AUTO_RETURN_MS" "Long" "Public" $true "6000"; $a.IsConst = $true; $a.Update() | Out-Null

    # ---------------- data ----------------
    $e = Add-Element $dat "RemoteAccessRepository" "Class"; $Els.Remote = $e
    $null = Add-Attr $e "service" "ApiService" "Private"
    $null = Add-Op $e "logIn" "OperationResult<MobileSession>" @("identifier:String")
    $null = Add-Op $e "logOut" "OperationResult<Unit>" @("session:MobileSession")
    $null = Add-Op $e "getPresence" "OperationResult<PresenceState>" @("door:AccessDoor")
    $null = Add-Op $e "sendRequest" "OperationResult<AccessRequest>" @("session:MobileSession", "requestId:UUID", "door:AccessDoor")
    $null = Add-Op $e "getRequestStatus" "OperationResult<AccessRequest>" @("requestId:UUID", "door:AccessDoor")
    $null = Add-Op $e "mapAttempt" "OperationResult<AccessRequest>" @("dto:MobileAccessResponse?", "requestId:UUID", "door:AccessDoor") "Private"
    $null = Add-Op $e "runSafely" "OperationResult<T>" @("retryableOnIo:Boolean", "block:suspend () -> OperationResult<T>") "Private"
    $null = Add-Op $e "readError" "String?" @("response:Response<*>") "Private"
    $null = Add-Op $e "readRetryAfter" "Long" @("response:Response<*>") "Private"

    $e = Add-Element $dat "ApiService" "Interface" "Retrofit"; $Els.ApiService = $e
    $null = Add-Op $e "login" "Response<LoginResponse>" @("request:LoginRequest") -abstract $true
    $null = Add-Op $e "logout" "Response<Unit>" @("request:LogoutRequest") -abstract $true
    $null = Add-Op $e "getPresence" "Response<PresenceResponse>" @("door:String") -abstract $true
    $null = Add-Op $e "requestAccess" "Response<MobileAccessResponse>" @("request:MobileAccessRequest") -abstract $true
    $null = Add-Op $e "getAccessStatus" "Response<MobileAccessResponse>" @("requestId:String") -abstract $true

    $e = Add-Element $dat "ApiClient" "Class" "object"; $Els.ApiClient = $e
    $null = Add-Attr $e "loggingInterceptor" "HttpLoggingInterceptor" "Private"
    $null = Add-Op $e "normalizeUrl" "String" @("url:String")
    $null = Add-Op $e "createRepository" "RemoteAccessRepository" @("settings:ServerSettings")

    $e = Add-Element $dat "ServerSettings" "Class"; $Els.Settings = $e
    $null = Add-Attr $e "prefs" "SharedPreferences" "Private"
    $null = Add-Attr $e "address" "String"
    $a = Add-Attr $e "DEFAULT_PORT" "Int" "Public" $true "8443"; $a.IsConst = $true; $a.Update() | Out-Null
    $null = Add-Op $e "change" "Boolean" @("text:String")
    $null = Add-Op $e "fromUserInput" "String?" @("text:String") -static $true

    $e = Add-Element $dat "DeviceBiometrics" "Class"; $Els.Bio = $e
    $null = Add-Attr $e "prefs" "SharedPreferences" "Private"
    $a = Add-Attr $e "KEY_IDENTIFIER" "String" "Private" $true '"identifier"'; $a.IsConst = $true; $a.Update() | Out-Null
    $a = Add-Attr $e "AUTHENTICATORS" "Int" "Private" $true "BIOMETRIC_WEAK or DEVICE_CREDENTIAL"; $a.IsConst = $true; $a.Update() | Out-Null
    $null = Add-Attr $e "CANCEL_CODES" "Set<Int>" "Private" $true
    $null = Add-Op $e "available" "Boolean" @("context:Context")
    $null = Add-Op $e "linkedIdentifier" "String?"
    $null = Add-Op $e "link" "void" @("identifier:String")
    $null = Add-Op $e "verifyUser" "Boolean" @("activity:FragmentActivity")
    $Els.BioError = Add-Element $dat "BiometricError" "Class" "Exception"

    $dto = @{
        LoginRequest = @(,@("identifier", "String"))
        LoginResponse = @(,@("sessionToken", "String?"))
        LogoutRequest = @(,@("sessionToken", "String"))
        PresenceResponse = @(@("door", "String?"), @("present", "Boolean"))
        MobileAccessRequest = @(@("sessionToken", "String"), @("door", "String"), @("requestId", "String"))
        MobileAccessResponse = @(@("requestId", "String?"), @("door", "String?"), @("result", "String?"))
    }
    foreach ($k in @("LoginRequest", "LoginResponse", "LogoutRequest", "PresenceResponse", "MobileAccessRequest", "MobileAccessResponse")) {
        $e = Add-Element $dat $k "Class" "DTO"; $Els[$k] = $e
        foreach ($p in $dto[$k]) { $null = Add-Attr $e $p[0] $p[1] }
    }

    # ---------------- navigation ----------------
    $e = Add-Element $nav "AppNavigation" "Class" "Composable"; $Els.AppNav = $e
    $null = Add-Attr $e "navController" "NavHostController"
    $e = Add-Element $nav "Routes" "Class" "object"; $Els.Routes = $e
    foreach ($c in @(@("IDENTIFICATION", '"identification"'), @("REQUEST", '"request"'), @("RESULT", '"result"'))) { $a = Add-Attr $e $c[0] "String" "Public" $true $c[1]; $a.IsConst = $true; $a.Update() | Out-Null }
    $e = Add-Element $top "MainActivity" "Class" "FragmentActivity"; $Els.Main = $e
    $null = Add-Op $e "onCreate" "void" @("savedInstanceState:Bundle?")

    # ---------------- relationships ----------------
    $null = Add-Link $Els.MobileSession $Els.IdentifiedUser "Association" "" "user" "" "0..1" 1
    $null = Add-Link $Els.AccessRequest $Els.AccessDoor "Association" "" "door" "" "1"
    $null = Add-Link $Els.AccessRequest $Els.RequestStatus "Association" "" "status" "" "1"
    $null = Add-Link $Els.AccessRequest $Els.AccessResult "Association" "" "result" "" "0..1"
    $null = Add-Link $Els.PresenceState $Els.AccessDoor "Association" "" "door" "" "1"
    foreach ($k in @("PresActive", "PresInactive", "PresUnknown")) { $null = Add-Link $Els[$k] $Els.PresenceState "Generalization" }
    foreach ($k in @("OpSuccess", "OpInvalid", "OpRejection", "OpRate", "OpFailure")) { $null = Add-Link $Els[$k] $Els.OperationResult "Generalization" }
    $null = Add-Link $Els.AccessRepository $Els.OperationResult "Dependency" "return"
    $null = Add-Link $Els.AccessRepository $Els.MobileSession "Dependency"
    $null = Add-Link $Els.AccessRepository $Els.AccessRequest "Dependency"
    $null = Add-Link $Els.AccessRepository $Els.PresenceState "Dependency"

    $null = Add-Link $Els.AccessViewModel $Els.AccessRepository "Association" "" "repository" "" "1"
    $null = Add-Link $Els.AccessViewModel $Els.AccessUiState "Association" "" "uiState" "" "1" 2
    $null = Add-Link $Els.AccessUiState $Els.AccessScreen "Association" "" "screen" "" "1"
    $null = Add-Link $Els.AccessUiState $Els.MobileSession "Association" "" "session" "" "0..1" 1
    $null = Add-Link $Els.AccessUiState $Els.AccessRequest "Association" "" "request" "" "0..1" 1
    $null = Add-Link $Els.AccessUiState $Els.PresenceState "Association" "" "presence" "" "0..1" 1
    $null = Add-Link $Els.AccessUiState $Els.AccessResult "Association" "" "finalResult" "" "0..1"
    $null = Add-Link $Els.AccessUiState $Els.UiText "Association" "" "message" "" "0..1" 1
    $null = Add-Link $Els.UiResource $Els.UiText "Realisation"
    $null = Add-Link $Els.UiPlain $Els.UiText "Realisation"

    $null = Add-Link $Els.Remote $Els.AccessRepository "Realisation"
    $null = Add-Link $Els.Remote $Els.ApiService "Association" "" "service" "" "1"
    $null = Add-Link $Els.ApiClient $Els.ApiService "Dependency" "create"
    $null = Add-Link $Els.ApiClient $Els.Remote "Dependency" "create"
    foreach ($k in @("LoginRequest", "LoginResponse", "LogoutRequest", "PresenceResponse", "MobileAccessRequest", "MobileAccessResponse")) { $null = Add-Link $Els.ApiService $Els[$k] "Dependency" }
    $null = Add-Link $Els.Bio $Els.BioError "Dependency" "throw"

    $null = Add-Link $Els.Main $Els.AppNav "Dependency"
    $null = Add-Link $Els.AppNav $Els.Routes "Dependency"
    $null = Add-Link $Els.AppNav $Els.AccessViewModel "Association" "" "viewModel" "" "1"
    $null = Add-Link $Els.AppNav $Els.ApiClient "Dependency" "" "createRepository()"
    $null = Add-Link $Els.AppNav $Els.Settings "Dependency"
    $null = Add-Link $Els.ApiClient $Els.Settings "Dependency" "" "address"
    foreach ($k in @("Ident", "Req", "Res", "Bio")) { $null = Add-Link $Els.AppNav $Els[$k] "Dependency" }
    $null = Add-Link $Els.Ident $Els.Bio "Dependency"
    $null = Add-Link $Els.Req $Els.AccessDoor "Dependency"
    $null = Add-Link $Els.Res $Els.AccessResult "Dependency"

    $nRepo = Add-Element $top "" "Note" "" "Object-oriented contract (C6): the ViewModel does not know Retrofit nor Team 3's routes. The app only talks to the central server. JUnit tests use a fake repository."
    $nRes = Add-Element $top "" "Note" "" "The app never decides permissions. NO_PERMISSION, NOT_RECOGNIZED and SYSTEM_ERROR are decided by the central server (Team 3). ""authorized"" is not final: the request stays PENDING until the door node (Teams 1 and 2) reports DOOR_OPENED, INTERLOCK_BLOCKED, ALARM_ACTIVE, NO_PRESENCE or OPENING_FAILED."
    $null = Add-Link $nRepo $Els.AccessRepository "NoteLink"
    $null = Add-Link $nRes $Els.AccessResult "NoteLink"

    $dg = Add-Diagram $top "C8 - Classes" "Logical"
    $Els.NoteRepo = $nRepo; $Els.NoteRes = $nRes
    $cols = @(
        @("Main", "AppNav", "Routes", "Ident", "Req", "Res"),
        @("AccessViewModel", "AccessUiState", "AccessScreen"),
        @("UiText", "UiResource", "UiPlain", "MobileSession", "IdentifiedUser"),
        @("AccessRepository", "NoteRepo", "OperationResult", "OpSuccess", "OpInvalid", "OpRejection", "OpRate", "OpFailure"),
        @("AccessRequest", "AccessDoor", "RequestStatus", "AccessResult", "NoteRes"),
        @("PresenceState", "PresActive", "PresInactive", "PresUnknown"),
        @("Remote", "ApiService", "ApiClient", "Settings"),
        @("LoginRequest", "LoginResponse", "LogoutRequest", "PresenceResponse", "MobileAccessRequest", "MobileAccessResponse", "Bio", "BioError")
    )
    $colEls = @(); foreach ($c in $cols) { $list = @(); foreach ($k in $c) { $list += $Els[$k] }; $colEls += ,$list }
    Place-Columns $dg $colEls
    Export-DiagramPng $r $dg (Join-Path $OutDir "ea_02_classes.png")
    $count = 0; foreach ($pk in @($dom, $ui, $dat, $nav)) { $pk.Elements.Refresh(); $count += $pk.Elements.Count }
    "ok classes: $count elements in packages"
}
finally {
    $r.CloseFile()
    $r.Exit()
}
