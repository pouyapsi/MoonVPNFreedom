$base="app\src\main\java\com\moonvpn\freedom"

$folders=@(
"core","common","di","navigation","manager","assistant","utils","worker","receiver",

"data",
"data\api",
"data\database",
"data\database\dao",
"data\database\entity",
"data\database\converter",
"data\local",
"data\remote",
"data\repository",
"data\model",
"data\mapper",

"domain",
"domain\model",
"domain\repository",
"domain\usecase",

"network",
"network\interceptor",

"service",

"ssh",
"ssh\command",
"ssh\installer",
"ssh\migration",
"ssh\optimizer",

"ssl",
"dns",
"docker",
"firewall",
"relay",
"optimizer",
"health",
"backup",
"plugin",

"ui",
"ui\components",
"ui\dialog",
"ui\widgets",

"feature"
)

$features=@(
"splash","usermode","dashboard","login","server","wizard","installer",
"migration","relay","optimizer","health","assistant","backup",
"settings","plugins","subscription","user","panel","logs",
"monitor","about","support","update"
)

foreach($d in $folders){
    New-Item -ItemType Directory -Force "$base\$d" | Out-Null
}

foreach($f in $features){

    $p="$base\feature\$f"

    New-Item -ItemType Directory -Force $p | Out-Null

    @(
    "Screen.kt",
    "ViewModel.kt",
    "Repository.kt",
    "UseCase.kt",
    "State.kt",
    "Event.kt",
    "UiState.kt",
    "Route.kt",
    "Contract.kt",
    "Mapper.kt"
    ) | %{

        if(!(Test-Path "$p\$_")){
            New-Item -ItemType File "$p\$_" | Out-Null
        }

    }

}

1..200 | %{

    if(!(Test-Path "$base\data\repository\Repository$_.kt")){
        New-Item -ItemType File "$base\data\repository\Repository$_.kt" | Out-Null
    }

    if(!(Test-Path "$base\domain\model\Model$_.kt")){
        New-Item -ItemType File "$base\domain\model\Model$_.kt" | Out-Null
    }

    if(!(Test-Path "$base\domain\usecase\UseCase$_.kt")){
        New-Item -ItemType File "$base\domain\usecase\UseCase$_.kt" | Out-Null
    }

    if(!(Test-Path "$base\data\database\entity\Entity$_.kt")){
        New-Item -ItemType File "$base\data\database\entity\Entity$_.kt" | Out-Null
    }

}

1..120 | %{

    if(!(Test-Path "$base\ui\components\Component$_.kt")){
        New-Item -ItemType File "$base\ui\components\Component$_.kt" | Out-Null
    }

}

Write-Host "Moon VPN Freedom architecture created."