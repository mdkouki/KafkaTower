<script>
	import { fly } from 'svelte/transition';
	import { motionParams } from './motion.js';
	import { authError } from './auth.js';
	import Logo from './Logo.svelte';

	export let authMode;

	let username = '';
	let password = '';
	let isLoading = false;

	function handleLogin() {
		isLoading = true;
		const form = document.createElement('form');
		form.method = 'POST';
		form.action = '/login';

		const usernameInput = document.createElement('input');
		usernameInput.type = 'hidden';
		usernameInput.name = 'username';
		usernameInput.value = username;

		const passwordInput = document.createElement('input');
		passwordInput.type = 'hidden';
		passwordInput.name = 'password';
		passwordInput.value = password;

		form.appendChild(usernameInput);
		form.appendChild(passwordInput);
		document.body.appendChild(form);
		form.submit();
	}
</script>

<div class="login-container">
	<div class="login-glow" aria-hidden="true"></div>

	<div class="login-box" in:fly={motionParams({ y: 16, duration: 320 })}>
		<div class="brand">
			<Logo size={32} />
			<h1 translate="no">KafkaTower</h1>
		</div>
		<p class="subtitle">Sign in to continue to your Kafka operations console</p>

		{#if $authError}
			<div class="error-message" role="alert" in:fly={motionParams({ y: -6, duration: 180 })}>
				<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
					<circle cx="12" cy="12" r="10"/>
					<line x1="12" y1="8" x2="12" y2="12"/>
					<line x1="12" y1="16" x2="12.01" y2="16"/>
				</svg>
				{$authError}
			</div>
		{/if}

		{#if authMode === 'oidc'}
			<a href="/oauth2/authorization/oidc" class="btn btn-primary">
				Continue with SSO
			</a>
		{:else}
			<form on:submit|preventDefault={handleLogin}>
				<div class="form-group">
					<label for="username">Username</label>
					<input
						id="username"
						type="text"
						name="username"
						autocomplete="username"
						spellcheck="false"
						bind:value={username}
						disabled={isLoading}
						placeholder="e.g. jane.doe…"
						required
					/>
				</div>

				<div class="form-group">
					<label for="password">Password</label>
					<input
						id="password"
						type="password"
						name="password"
						autocomplete="current-password"
						bind:value={password}
						disabled={isLoading}
						placeholder="Your password…"
						required
					/>
				</div>

				<button type="submit" class="btn btn-primary" disabled={isLoading}>
					{isLoading ? 'Signing In…' : 'Sign In'}
				</button>
			</form>
		{/if}
	</div>
</div>

<style>
	.login-container {
		position: relative;
		display: flex;
		justify-content: center;
		align-items: center;
		height: 100dvh;
		background: var(--color-bg);
		overflow: hidden;
	}

	.login-glow {
		position: absolute;
		inset: 0;
		background:
			radial-gradient(560px circle at 18% 20%, color-mix(in srgb, var(--color-accent) 14%, transparent), transparent 60%),
			radial-gradient(480px circle at 85% 80%, color-mix(in srgb, var(--color-accent-2) 10%, transparent), transparent 60%);
		pointer-events: none;
	}

	.login-box {
		position: relative;
		background: var(--color-surface);
		border: 1px solid var(--color-border);
		padding: 36px 36px 32px;
		border-radius: var(--radius-lg);
		box-shadow: var(--shadow-lg), var(--highlight-top);
		width: 100%;
		max-width: 380px;
	}

	.brand {
		display: flex;
		align-items: center;
		justify-content: center;
		gap: 10px;
		margin-bottom: 6px;
	}

	h1 {
		margin: 0;
		text-align: center;
		color: var(--color-text-primary);
		font-size: 20px;
		font-weight: 700;
	}

	.subtitle {
		text-align: center;
		color: var(--color-text-muted);
		margin: 0 0 26px;
		font-size: 13px;
		line-height: 1.5;
	}

	.error-message {
		display: flex;
		align-items: center;
		gap: 8px;
		background: var(--color-danger-soft);
		border: 1px solid var(--color-danger-border);
		color: var(--color-danger);
		padding: 10px 12px;
		border-radius: var(--radius-sm);
		margin-bottom: 18px;
		font-size: 13px;
	}

	form {
		display: flex;
		flex-direction: column;
		gap: 16px;
	}

	.form-group {
		display: flex;
		flex-direction: column;
		gap: 6px;
	}

	label {
		color: var(--color-text-secondary);
		font-weight: 500;
		font-size: 12.5px;
	}

	input {
		padding: 10px 12px;
		border: 1px solid var(--color-border);
		border-radius: var(--radius-sm);
		font-size: 14px;
		background: var(--color-surface-sunken);
		color: var(--color-text-primary);
		transition: border-color var(--duration-base) ease, box-shadow var(--duration-base) ease;
	}

	input::placeholder { color: var(--color-text-muted); }

	input:focus-visible {
		border-color: var(--color-accent);
		box-shadow: 0 0 0 3px var(--color-accent-light);
	}

	input:disabled {
		opacity: 0.6;
		cursor: not-allowed;
	}

	.btn {
		padding: 11px 16px;
		border: none;
		border-radius: var(--radius-sm);
		font-size: 14px;
		font-weight: 600;
		cursor: pointer;
		transition: transform var(--duration-fast) var(--ease-spring), box-shadow var(--duration-base) ease;
		text-decoration: none;
		display: inline-block;
		text-align: center;
		margin-top: 4px;
	}

	.btn-primary {
		background: var(--gradient-accent);
		color: var(--color-on-accent);
	}

	.btn-primary:hover:not(:disabled) {
		box-shadow: var(--shadow-glow);
	}

	.btn-primary:active:not(:disabled) {
		transform: scale(0.98);
	}

	.btn-primary:disabled {
		opacity: 0.6;
		cursor: not-allowed;
	}
</style>
