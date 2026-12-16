import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/screens/retry_cooldown.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/profile_api.dart';
import 'package:travel_app/services/token_storage.dart';
import 'package:travel_app/theme/app_palette.dart';
import 'package:travel_app/widgets/app_button.dart';
import 'package:travel_app/widgets/app_text_field.dart';

class ChangePasswordScreen extends ConsumerStatefulWidget {
  const ChangePasswordScreen({super.key});

  @override
  ConsumerState<ChangePasswordScreen> createState() =>
      _ChangePasswordScreenState();
}

class _ChangePasswordScreenState extends ConsumerState<ChangePasswordScreen> {
  final _formKey = GlobalKey<FormState>();
  final _current = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();

  var _loading = false;
  var _obscureCurrent = true;
  var _obscurePassword = true;
  var _obscureConfirm = true;
  String? _currentError;
  String? _passwordError;
  String? _formError;
  late final _cooldown = RetryCooldown(onChanged: _refresh);

  @override
  void dispose() {
    _current.dispose();
    _password.dispose();
    _confirm.dispose();
    _cooldown.dispose();
    super.dispose();
  }

  void _refresh() {
    if (mounted) {
      setState(() {});
    }
  }

  Future<void> _submit() async {
    setState(() {
      _currentError = null;
      _passwordError = null;
      _formError = null;
    });
    if (!_formKey.currentState!.validate()) {
      return;
    }

    setState(() => _loading = true);
    final api = ref.read(profileApiProvider);
    final storage = ref.read(tokenStorageProvider);
    try {
      final token = await api.changePassword(
        currentPassword: _current.text,
        newPassword: _password.text,
      );
      await storage.saveToken(token);
      if (mounted) {
        context.pop(true);
      }
    } on ApiException catch (error) {
      if (!mounted) {
        return;
      }
      setState(() {
        _currentError = error.fieldErrors['currentPassword'];
        _passwordError = error.fieldErrors['newPassword'];
        if (error.fieldErrors.isEmpty) {
          _formError = error.message;
        }
      });
      final retryAfter = error.retryAfter;
      if (retryAfter != null) {
        _cooldown.start(retryAfter);
      }
    } finally {
      if (mounted) {
        setState(() => _loading = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;

    return PopScope(
      canPop: !_loading,
      child: Scaffold(
        body: SafeArea(
          child: ListView(
            padding: const EdgeInsets.fromLTRB(24, 12, 24, 24),
            children: [
              Align(
                alignment: Alignment.centerLeft,
                child: IconButton(
                  onPressed: _loading ? null : () => context.pop(),
                  icon: const Icon(Icons.arrow_back),
                ),
              ),
              Text(
                'Zmień hasło',
                style: theme.textTheme.headlineMedium?.copyWith(fontSize: 26),
              ),
              const SizedBox(height: 4),
              Text(
                'Podaj obecne hasło i wybierz nowe.',
                style: theme.textTheme.bodyMedium?.copyWith(
                  color: colors.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 24),
              Form(
                key: _formKey,
                child: Column(
                  children: [
                    AppTextField(
                      label: 'Obecne hasło',
                      controller: _current,
                      errorText: _currentError,
                      enabled: !_loading,
                      obscureText: _obscureCurrent,
                      textInputAction: TextInputAction.next,
                      prefixIcon: const Icon(Icons.lock_outline),
                      suffixIcon: IconButton(
                        onPressed: _loading
                            ? null
                            : () => setState(
                                () => _obscureCurrent = !_obscureCurrent,
                              ),
                        icon: Icon(
                          _obscureCurrent
                              ? Icons.visibility_outlined
                              : Icons.visibility_off_outlined,
                        ),
                      ),
                      onChanged: (_) {
                        if (_currentError != null) {
                          setState(() => _currentError = null);
                        }
                      },
                      validator: (value) {
                        if (value == null || value.isEmpty) {
                          return 'Obecne hasło jest wymagane.';
                        }
                        return null;
                      },
                    ),
                    const SizedBox(height: 16),
                    AppTextField(
                      label: 'Nowe hasło',
                      controller: _password,
                      errorText: _passwordError,
                      enabled: !_loading,
                      obscureText: _obscurePassword,
                      textInputAction: TextInputAction.next,
                      helperText: 'Od 8 do 64 znaków',
                      prefixIcon: const Icon(Icons.lock_outline),
                      suffixIcon: IconButton(
                        onPressed: _loading
                            ? null
                            : () => setState(
                                () => _obscurePassword = !_obscurePassword,
                              ),
                        icon: Icon(
                          _obscurePassword
                              ? Icons.visibility_outlined
                              : Icons.visibility_off_outlined,
                        ),
                      ),
                      onChanged: (_) {
                        if (_passwordError != null) {
                          setState(() => _passwordError = null);
                        }
                      },
                      validator: (value) {
                        if (value == null || value.isEmpty) {
                          return 'Hasło jest wymagane.';
                        }
                        if (value.length < 8 || value.length > 64) {
                          return 'Hasło musi mieć od 8 do 64 znaków.';
                        }
                        if (utf8.encode(value).length > 72) {
                          return 'Hasło jest zbyt długie. Skróć je lub użyj mniej znaków specjalnych i polskich liter.';
                        }
                        if (value == _current.text) {
                          return 'Nowe hasło musi się różnić od obecnego.';
                        }
                        return null;
                      },
                    ),
                    const SizedBox(height: 16),
                    AppTextField(
                      label: 'Powtórz hasło',
                      controller: _confirm,
                      enabled: !_loading,
                      obscureText: _obscureConfirm,
                      textInputAction: TextInputAction.done,
                      prefixIcon: const Icon(Icons.lock_outline),
                      suffixIcon: IconButton(
                        onPressed: _loading
                            ? null
                            : () => setState(
                                () => _obscureConfirm = !_obscureConfirm,
                              ),
                        icon: Icon(
                          _obscureConfirm
                              ? Icons.visibility_outlined
                              : Icons.visibility_off_outlined,
                        ),
                      ),
                      validator: (value) {
                        if (value == null || value.isEmpty) {
                          return 'Powtórz hasło.';
                        }
                        if (value != _password.text) {
                          return 'Hasła nie są takie same';
                        }
                        return null;
                      },
                    ),
                    if (_formError != null) ...[
                      const SizedBox(height: 12),
                      Align(
                        alignment: Alignment.centerLeft,
                        child: Text(
                          _formError!,
                          style: theme.textTheme.labelLarge?.copyWith(
                            color: colors.error,
                          ),
                        ),
                      ),
                    ],
                    const SizedBox(height: 24),
                    AppButton(
                      label: 'Zmień hasło',
                      isLoading: _loading,
                      onPressed: _cooldown.isActive ? null : _submit,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
