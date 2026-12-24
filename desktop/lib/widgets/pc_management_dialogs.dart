import 'dart:io';
import 'package:file_picker/file_picker.dart';
import 'package:material_ui/material_ui.dart';
import '../core/app_controller.dart';
import '../core/models.dart';
import '../screens/detail_actor_screens.dart';
import '../theme/doodle_kit.dart';
import '../theme/idj_theme.dart';
import 'desktop_chrome.dart';

/// Unified Modal for adding Plugins, Subscriptions, and Local Bundles/Backups.
class AddPluginOrCmsDialog extends StatefulWidget {
  final AppController ctrl;
  final int initialTab; // 0: 在线链接/订阅, 1: 粘贴插件/JSON

  const AddPluginOrCmsDialog({
    super.key,
    required this.ctrl,
    this.initialTab = 0,
  });

  @override
  State<AddPluginOrCmsDialog> createState() => _AddPluginOrCmsDialogState();
}

class _AddPluginOrCmsDialogState extends State<AddPluginOrCmsDialog> {
  late int _tab;
  final _urlCtrl = TextEditingController();
  final _pasteCtrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _tab = widget.initialTab.clamp(0, 1);
  }

  @override
  void dispose() {
    _urlCtrl.dispose();
    _pasteCtrl.dispose();
    super.dispose();
  }

  Future<void> _importUrl() async {
    final u = _urlCtrl.text.trim();
    if (u.isEmpty) {
      widget.ctrl.showToast('请输入订阅地址或插件链接');
      return;
    }
    final ok = await widget.ctrl.importUrlSmart(u);
    if (ok && mounted) Navigator.of(context).pop(true);
  }

  Future<void> _pickFile() async {
    final res = await FilePicker.platform.pickFiles(
      type: Platform.isMacOS ? FileType.any : FileType.custom,
      allowedExtensions: Platform.isMacOS ? null : ['idjplugin', 'idjbackup', 'json', 'js'],
    );
    final path = res?.files.single.path;
    if (path == null) return;
    await widget.ctrl.handleDroppedFile(path);
    if (mounted) Navigator.of(context).pop(true);
  }

  Future<void> _importPasted() async {
    final text = _pasteCtrl.text.trim();
    if (text.isEmpty) {
      widget.ctrl.showToast('请先粘贴插件 JSON 内容');
      return;
    }
    final ok = await widget.ctrl.installPluginText(text);
    if (ok && mounted) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    return Dialog(
      backgroundColor: Colors.transparent,
      child: YMDockSurface(
        radius: 24,
        padding: const EdgeInsets.all(24),
        child: SizedBox(
          width: 580,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Container(
                    width: 36,
                    height: 36,
                    decoration: BoxDecoration(color: c.accentSoft, borderRadius: BorderRadius.circular(11)),
                    child: Icon(Icons.extension_rounded, color: c.accent, size: 20),
                  ),
                  const SizedBox(width: 12),
                  Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('添加插件与订阅',
                          style: TextStyle(color: c.text, fontSize: 17, fontWeight: FontWeight.w800)),
                      Text('支持 .idjplugin、订阅源与跨端 .idjbackup 备份',
                          style: TextStyle(color: c.secondary, fontSize: 11.5)),
                    ],
                  ),
                  const Spacer(),
                  IconButton(
                    visualDensity: VisualDensity.compact,
                    onPressed: () => Navigator.of(context).pop(false),
                    icon: Icon(Icons.close_rounded, color: c.secondary, size: 20),
                  ),
                ],
              ),
              const SizedBox(height: 16),
              YMSegmentedTabs(
                labels: const ['在线链接 / 订阅', '粘贴内容 / 文件'],
                selectedIndex: _tab,
                onChanged: (i) => setState(() => _tab = i),
              ),
              const SizedBox(height: 18),
              AnimatedSwitcher(
                duration: const Duration(milliseconds: 180),
                child: switch (_tab) {
                  0 => Column(
                      key: const ValueKey('p_url'),
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('插件或订阅地址', style: TextStyle(color: c.text, fontSize: 13.5, fontWeight: FontWeight.w700)),
                        const SizedBox(height: 6),
                        Text('支持 subscription.json、.idjplugin 与 MusicFree plugins.json',
                            style: TextStyle(color: c.secondary, fontSize: 12)),
                        const SizedBox(height: 12),
                        YMTextField(
                          controller: _urlCtrl,
                          placeholder: 'https://example.com/subscription.json',
                          leadingIcon: Icons.link_rounded,
                          mono: true,
                          onSubmitted: (_) => _importUrl(),
                        ),
                        const SizedBox(height: 18),
                        Row(
                          children: [
                            YMAsyncButton(
                              label: '导入本地文件 / 备份',
                              loadingLabel: '导入中…',
                              icon: Icons.folder_open_rounded,
                              height: 38,
                              onPressed: _pickFile,
                            ),
                            const Spacer(),
                            YMAsyncButton(
                              label: '立即导入',
                              loadingLabel: '正在拉取…',
                              icon: Icons.download_rounded,
                              filled: true,
                              height: 38,
                              loading: widget.ctrl.importingSource,
                              onPressed: _importUrl,
                            ),
                          ],
                        ),
                      ],
                    ),
                  _ => Column(
                      key: const ValueKey('p_paste'),
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('直接粘贴插件包 JSON',
                            style: TextStyle(color: c.text, fontSize: 13.5, fontWeight: FontWeight.w700)),
                        const SizedBox(height: 10),
                        Container(
                          height: 164,
                          decoration: BoxDecoration(
                            color: c.surface,
                            borderRadius: BorderRadius.circular(14),
                            border: Border.all(color: c.hairline),
                          ),
                          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                          child: TextField(
                            controller: _pasteCtrl,
                            maxLines: null,
                            expands: true,
                            style: IdjFonts.monoStyle(color: c.text, fontSize: 12, height: 1.4),
                            decoration: InputDecoration(
                              border: InputBorder.none,
                              hintText: '粘贴 .idjplugin 全文 JSON…',
                              hintStyle: TextStyle(color: c.tertiary, fontSize: 12.5),
                            ),
                          ),
                        ),
                        const SizedBox(height: 16),
                        Row(
                          children: [
                            YMAsyncButton(
                              label: '选择本地文件',
                              loadingLabel: '导入中…',
                              icon: Icons.upload_file_rounded,
                              height: 38,
                              onPressed: _pickFile,
                            ),
                            const Spacer(),
                            YMAsyncButton(
                              label: '解析并安装',
                              loadingLabel: '安装中…',
                              icon: Icons.check_rounded,
                              filled: true,
                              height: 38,
                              onPressed: _importPasted,
                            ),
                          ],
                        ),
                      ],
                    ),
                },
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Per-plugin Settings, Extra Mirror Domains & Login Management Modal (mobile parity).
class PluginConfigDialog extends StatefulWidget {
  final AppController ctrl;
  final String pluginId;

  const PluginConfigDialog({
    super.key,
    required this.ctrl,
    required this.pluginId,
  });

  @override
  State<PluginConfigDialog> createState() => _PluginConfigDialogState();
}

class _PluginConfigDialogState extends State<PluginConfigDialog> {
  final Map<String, TextEditingController> _settingCtrls = {};
  final _domainCtrl = TextEditingController();

  InstalledPlugin? get _plugin => widget.ctrl.plugins.where((p) => p.id == widget.pluginId).firstOrNull;

  @override
  void initState() {
    super.initState();
    final pl = _plugin;
    if (pl != null) {
      for (final spec in pl.settingSpecs) {
        final cur = pl.settings[spec.key] ?? spec.defaultValue ?? '';
        _settingCtrls[spec.key] = TextEditingController(text: cur);
      }
    }
  }

  @override
  void dispose() {
    for (final c in _settingCtrls.values) {
      c.dispose();
    }
    _domainCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final c = context.idj;
    final ctrl = widget.ctrl;
    final pl = _plugin;
    if (pl == null) {
      return const SizedBox.shrink();
    }
    final prof = ctrl.accountProfiles[pl.id];

    return Dialog(
      backgroundColor: Colors.transparent,
      child: YMDockSurface(
        radius: 24,
        padding: const EdgeInsets.all(24),
        child: SizedBox(
          width: 560,
          child: ConstrainedBox(
            constraints: const BoxConstraints(maxHeight: 620),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Container(
                      width: 36,
                      height: 36,
                      decoration: BoxDecoration(color: c.accentSoft, borderRadius: BorderRadius.circular(11)),
                      child: Icon(Icons.tune_rounded, color: c.accent, size: 20),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text('${pl.name} · 插件配置',
                              style: TextStyle(color: c.text, fontSize: 16.5, fontWeight: FontWeight.w800)),
                          Text('v${pl.version} · ${pl.id} · ${pl.author}',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: IdjFonts.monoStyle(color: c.secondary, fontSize: 11.5)),
                        ],
                      ),
                    ),
                    IconButton(
                      visualDensity: VisualDensity.compact,
                      onPressed: () => Navigator.of(context).pop(),
                      icon: Icon(Icons.close_rounded, color: c.secondary, size: 20),
                    ),
                  ],
                ),
                const SizedBox(height: 14),
                Divider(color: c.hairline, height: 1),
                const SizedBox(height: 14),
                Flexible(
                  child: SingleChildScrollView(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        // Account or Cloudflare/site Cookie quick section
                        if (pl.supportsCookieImport) ...[
                          Text(
                            pl.allowsLogin ? '账号与登录态' : '站点会话 / Cookie 导入',
                            style: TextStyle(color: c.text, fontSize: 13.5, fontWeight: FontWeight.w700),
                          ),
                          const SizedBox(height: 8),
                          Container(
                            padding: const EdgeInsets.all(12),
                            decoration: BoxDecoration(
                              color: c.surface,
                              borderRadius: BorderRadius.circular(14),
                              border: Border.all(color: c.hairline),
                            ),
                            child: Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    pl.allowsLogin
                                        ? (prof != null
                                              ? '已登录：${prof.nickname}${prof.cookieCount > 0 ? "（会话 ${prof.cookieCount} 项）" : ""}'
                                              : '尚未登录该插件账号')
                                        : '用于同步 Cloudflare 人机验证或网页会话 Cookie（无需账号登录）',
                                    style: TextStyle(
                                      color: (pl.allowsLogin && prof != null) ? c.accent : c.secondary,
                                      fontSize: 13,
                                      fontWeight: FontWeight.w600,
                                    ),
                                  ),
                                ),
                                const SizedBox(width: 8),
                                YMAsyncButton(
                                  label: pl.allowsLogin
                                      ? (prof != null ? '重新登录 / Cookie' : '账号登录')
                                      : '导入 Cookie',
                                  focused: true,
                                  height: 30,
                                  onPressed: () async {
                                    await showDialog(
                                      context: context,
                                      builder: (_) => QrLoginDialog(
                                        ctrl: ctrl,
                                        pluginId: pl.id,
                                        pluginName: pl.name,
                                        allowsLogin: pl.allowsLogin,
                                        supportsQr: pl.supportsQrLogin,
                                        loginUrl: pl.resolvedLoginUrl,
                                      ),
                                    );
                                    if (mounted) setState(() {});
                                  },
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(height: 18),
                        ],

                        // Plugin custom manifest settings
                        if (pl.settingSpecs.isNotEmpty) ...[
                          Row(
                            children: [
                              Text('插件参数设置', style: TextStyle(color: c.text, fontSize: 13.5, fontWeight: FontWeight.w700)),
                              const Spacer(),
                              YMAsyncButton(
                                label: '保存参数',
                                loadingLabel: '保存中…',
                                filled: true,
                                height: 30,
                                onPressed: () async {
                                  final map = <String, String>{};
                                  for (final e in _settingCtrls.entries) {
                                    map[e.key] = e.value.text;
                                  }
                                  await ctrl.updatePluginSettings(pl.id, map);
                                  if (mounted) setState(() {});
                                },
                              ),
                            ],
                          ),
                          const SizedBox(height: 10),
                          ...pl.settingSpecs.map((spec) {
                            final tc = _settingCtrls[spec.key]!;
                            return Padding(
                              padding: const EdgeInsets.only(bottom: 10),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(spec.name, style: TextStyle(color: c.secondary, fontSize: 12, fontWeight: FontWeight.w600)),
                                  const SizedBox(height: 5),
                                  if (spec.kind == 'select' && spec.options.isNotEmpty)
                                    Wrap(
                                      spacing: 6,
                                      runSpacing: 6,
                                      children: spec.options.map((opt) {
                                        final on = tc.text == opt;
                                        return YMControlSurface(
                                          radius: 999,
                                          height: 30,
                                          focused: on,
                                          padding: const EdgeInsets.symmetric(horizontal: 12),
                                          onTap: () => setState(() => tc.text = opt),
                                          child: Center(
                                            widthFactor: 1.0,
                                            child: Text(opt,
                                                style: TextStyle(
                                                    color: on ? c.accent : c.secondary,
                                                    fontSize: 12,
                                                    fontWeight: on ? FontWeight.w700 : FontWeight.w500)),
                                          ),
                                        );
                                      }).toList(),
                                    )
                                  else
                                    YMTextField(
                                      controller: tc,
                                      placeholder: spec.defaultValue ?? spec.key,
                                      obscureText: spec.kind == 'secret',
                                    ),
                                ],
                              ),
                            );
                          }),
                          const SizedBox(height: 12),
                        ],

                        // Authorized Domains & Mirror Domains
                        Text('授权访问域名（站点更换镜像时可在此追加）',
                            style: TextStyle(color: c.text, fontSize: 13.5, fontWeight: FontWeight.w700)),
                        const SizedBox(height: 8),
                        Wrap(
                          spacing: 6,
                          runSpacing: 6,
                          children: [
                            ...pl.httpDomains.map((d) => Container(
                                  padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
                                  decoration: BoxDecoration(
                                    color: c.surface,
                                    borderRadius: BorderRadius.circular(8),
                                    border: Border.all(color: c.hairline),
                                  ),
                                  child: Text(d, style: IdjFonts.monoStyle(color: c.secondary, fontSize: 11.5)),
                                )),
                            ...pl.extraDomains.map((d) => Container(
                                  padding: const EdgeInsets.fromLTRB(9, 3, 4, 3),
                                  decoration: BoxDecoration(
                                    color: c.accentSoft,
                                    borderRadius: BorderRadius.circular(8),
                                    border: Border.all(color: c.accent.withValues(alpha: 0.45)),
                                  ),
                                  child: Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Text(d, style: IdjFonts.monoStyle(color: c.accent, fontSize: 11.5, fontWeight: FontWeight.w700)),
                                      const SizedBox(width: 4),
                                      GestureDetector(
                                        onTap: () async {
                                          await ctrl.removePluginExtraDomain(pl.id, d);
                                          if (mounted) setState(() {});
                                        },
                                        child: Icon(Icons.close_rounded, size: 14, color: c.accent),
                                      ),
                                    ],
                                  ),
                                )),
                          ],
                        ),
                        const SizedBox(height: 10),
                        Row(
                          children: [
                            Expanded(
                              child: YMTextField(
                                controller: _domainCtrl,
                                placeholder: '添加镜像域名（如 mirror.example.com）',
                                leadingIcon: Icons.public_rounded,
                                mono: true,
                              ),
                            ),
                            const SizedBox(width: 8),
                            YMAsyncButton(
                              label: '授权域名',
                              loadingLabel: '添加中…',
                              focused: true,
                              height: 38,
                              onPressed: () async {
                                final ok = await ctrl.addPluginExtraDomain(pl.id, _domainCtrl.text);
                                if (ok && mounted) {
                                  _domainCtrl.clear();
                                  setState(() {});
                                }
                              },
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
