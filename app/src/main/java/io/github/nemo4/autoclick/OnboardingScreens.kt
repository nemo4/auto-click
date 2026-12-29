package io.github.nemo4.autoclick

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun ConsentScreen(onAgree: () -> Unit, onDecline: () -> Unit) = Page("접근성 권한 안내") {
    Text("이 앱은 접근성 서비스(AccessibilityService API)를 사용합니다.")
    Text("쓰는 곳", style = MaterialTheme.typography.titleMedium)
    Text("• 직접 정한 위치를 자동으로 누르고 밀기")
    Text("• 다른 앱 위에 컨트롤러와 위치 마커 띄우기")
    Text("• 실행 중 볼륨 키를 누르면 바로 멈추기")
    Text("• 대상 앱을 벗어나면 멈추도록, 앞에 있는 앱의 이름 확인하기")
    Text("하지 않는 것", style = MaterialTheme.typography.titleMedium)
    Text("• 화면의 글자나 입력 내용을 읽지 않습니다.")
    Text("• 스크립트나 사용 정보를 모으거나 밖으로 보내지 않습니다. 인터넷은 GitHub에서 새 버전을 확인하고 받을 때만 씁니다.")
    Button(onClick = onAgree, modifier = Modifier.fillMaxWidth()) { Text("동의하고 계속") }
    OutlinedButton(onClick = onDecline, modifier = Modifier.fillMaxWidth()) { Text("거부하고 닫기") }
}

@Composable
fun PermissionScreen(onBack: () -> Unit) = Page("접근성 서비스 켜기", onBack) {
    val context = LocalContext.current
    fun open(intent: Intent) = try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "설정 화면을 열 수 없습니다. 설정 앱에서 직접 찾아 주세요", Toast.LENGTH_LONG).show()
    }

    Text("서비스가 꺼져 있습니다. 켜면 이 화면이 자동으로 닫힙니다.")
    Text("1. 아래 버튼으로 접근성 설정을 엽니다.")
    Text("2. \"설치된 앱\"(또는 \"다운로드한 앱\")에서 \"자동 클릭\"을 찾아 켭니다.")
    Button(
        onClick = { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("접근성 설정 열기") }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Text("\"제한된 설정\"이라며 막힐 때", style = MaterialTheme.typography.titleMedium)
        Text("먼저 위에서 한 번 켜기를 시도한 다음, 앱 정보 화면 오른쪽 위 ⋮ 메뉴에서 \"제한된 설정 허용\"을 누르고 다시 켜세요.")
        OutlinedButton(
            onClick = {
                open(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("앱 정보 열기") }
    }
    Text("그래도 켤 수 없다면", style = MaterialTheme.typography.titleMedium)
    Text("Android의 고급 보호 모드가 켜진 기기에서는 이 앱을 쓸 수 없습니다.")
    Text("설치하려고 보안 설정을 잠시 껐다면 지금 다시 켜 두세요.")
}
