param()

$ErrorActionPreference = "Stop"

$adb = (Get-Command adb -ErrorAction Stop).Source
$rows = & $adb devices | Select-Object -Skip 1 | Where-Object { $_.Trim() -ne "" }

foreach ($row in $rows) {
    $serial = ($row -split "\s+")[0]
    $state = ($row -split "\s+")[1]
    if ($state -ne "device") {
        [pscustomobject]@{
            Serial = $serial
            State = $state
            Model = ""
            Product = ""
            Characteristics = ""
            IsWatch = $false
        }
        continue
    }

    $model = (& $adb -s $serial shell getprop ro.product.model).Trim()
    $product = (& $adb -s $serial shell getprop ro.product.name).Trim()
    $characteristics = (& $adb -s $serial shell getprop ro.build.characteristics).Trim()
    [pscustomobject]@{
        Serial = $serial
        State = $state
        Model = $model
        Product = $product
        Characteristics = $characteristics
        IsWatch = ($characteristics -match "watch")
    }
}
