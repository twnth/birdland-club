import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:share_plus/share_plus.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:webview_flutter/webview_flutter.dart';
import 'package:webview_flutter_android/webview_flutter_android.dart';

const appUrl = String.fromEnvironment(
  'BIRDLAND_URL',
  defaultValue: 'http://localhost:3000',
);
const microphone = MethodChannel('com.birdland.club/microphone');

void main() => runApp(const BirdlandApp());

class BirdlandApp extends StatelessWidget {
  const BirdlandApp({super.key});

  @override
  Widget build(BuildContext context) => MaterialApp(
    title: '버드랜드 클럽',
    debugShowCheckedModeBanner: false,
    theme: ThemeData(scaffoldBackgroundColor: const Color(0xFFF4F1E9)),
    home: const ClubWebView(),
  );
}

class ClubWebView extends StatefulWidget {
  const ClubWebView({super.key});

  @override
  State<ClubWebView> createState() => _ClubWebViewState();
}

class _ClubWebViewState extends State<ClubWebView> {
  late final WebViewController controller;
  bool loading = true;
  String? error;

  @override
  void initState() {
    super.initState();
    controller = WebViewController()
      ..setJavaScriptMode(JavaScriptMode.unrestricted)
      ..setBackgroundColor(const Color(0xFFF4F1E9))
      ..addJavaScriptChannel(
        'BirdlandExternal',
        onMessageReceived: (message) => _openExternal(message.message),
      )
      ..addJavaScriptChannel(
        'BirdlandDownload',
        onMessageReceived: (message) => _shareTopster(message.message),
      )
      ..setNavigationDelegate(
        NavigationDelegate(
          onPageStarted: (_) => setState(() { loading = true; error = null; }),
          onPageFinished: (_) async {
            if (mounted) setState(() => loading = false);
            await controller.runJavaScript('''
              document.addEventListener('click', function(event) {
                var link = event.target.closest('a[target="_blank"]');
                if (link && link.href) {
                  event.preventDefault();
                  BirdlandExternal.postMessage(link.href);
                }
              }, true);
            ''');
          },
          onWebResourceError: (failure) {
            if (failure.isForMainFrame == true && mounted) {
              setState(() { loading = false; error = '페이지에 연결할 수 없습니다. 인터넷 연결과 서버 주소를 확인해 주세요.'; });
            }
          },
          onNavigationRequest: (request) {
            final destination = Uri.tryParse(request.url);
            final appOrigin = Uri.tryParse(appUrl);
            if (destination == null || appOrigin == null) return NavigationDecision.prevent;
            if (destination.scheme == appOrigin.scheme && destination.host == appOrigin.host && destination.port == appOrigin.port) return NavigationDecision.navigate;
            _openExternal(request.url);
            return NavigationDecision.prevent;
          },
        ),
      )
      ..loadRequest(Uri.parse(appUrl));
    if (Platform.isAndroid) {
      final android = controller.platform as AndroidWebViewController;
      android.setOnShowFileSelector((params) async {
        final image = await ImagePicker().pickImage(source: ImageSource.gallery);
        return image == null ? <String>[] : <String>[image.path];
      });
      android.setOnPlatformPermissionRequest((request) async {
        if (!request.types.contains(WebViewPermissionResourceType.microphone)) {
          await request.deny();
          return;
        }
        final granted = await microphone.invokeMethod<bool>('requestMicrophone') ?? false;
        if (granted) {
          await request.grant();
        } else {
          await request.deny();
        }
      });
    }
  }

  Future<void> _openExternal(String raw) async {
    final uri = Uri.tryParse(raw);
    if (uri == null || !{'https', 'http'}.contains(uri.scheme)) return;
    await launchUrl(uri, mode: LaunchMode.externalApplication);
  }

  Future<void> _shareTopster(String dataUrl) async {
    final marker = 'data:image/png;base64,';
    if (!dataUrl.startsWith(marker)) return;
    try {
      final bytes = base64Decode(dataUrl.substring(marker.length));
      final directory = await getTemporaryDirectory();
      final file = File('${directory.path}/birdland-topster.png');
      await file.writeAsBytes(bytes);
      await Share.shareXFiles([XFile(file.path)], text: '나의 버드랜드 클럽 탑스터');
    } catch (_) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('탑스터 이미지를 공유하지 못했습니다.')));
    }
  }

  @override
  Widget build(BuildContext context) => PopScope(
    canPop: false,
    onPopInvokedWithResult: (didPop, result) async {
      if (didPop) return;
      if (await controller.canGoBack()) {
        await controller.goBack();
      } else {
        await SystemNavigator.pop();
      }
    },
    child: Scaffold(
      body: SafeArea(
        child: Stack(children: [
          WebViewWidget(controller: controller),
          if (loading) const LinearProgressIndicator(color: Color(0xFF254D71)),
          if (error != null) ColoredBox(
            color: const Color(0xFFF4F1E9),
            child: Center(child: Padding(
              padding: const EdgeInsets.all(28),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                const Text('BIRDLAND CLUB', style: TextStyle(fontSize: 22, fontWeight: FontWeight.bold, color: Color(0xFF183047))),
                const SizedBox(height: 16),
                Text(error!, textAlign: TextAlign.center),
                const SizedBox(height: 20),
                FilledButton(onPressed: () => controller.reload(), child: const Text('다시 연결')),
              ]),
            )),
          ),
        ]),
      ),
    ),
  );
}
