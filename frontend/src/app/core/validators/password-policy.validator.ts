import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

export interface PasswordPolicyEvaluation {
  minLength: boolean;
  hasUpper: boolean;
  hasLower: boolean;
  hasDigit: boolean;
  hasSpecial: boolean;
  allValid: boolean;
}

export const PASSWORD_MIN_LENGTH = 8;
export const PASSWORD_MAX_LENGTH = 72;

export function evaluatePasswordPolicy(password: string | null | undefined): PasswordPolicyEvaluation {
  const value = password ?? '';
  const minLength = value.length >= PASSWORD_MIN_LENGTH && value.length <= PASSWORD_MAX_LENGTH;
  const hasUpper = /\p{Lu}/u.test(value);
  const hasLower = /\p{Ll}/u.test(value);
  const hasDigit = /[0-9]/.test(value);
  const hasSpecial = /[^\p{L}\p{N}\s]/u.test(value);

  return {
    minLength,
    hasUpper,
    hasLower,
    hasDigit,
    hasSpecial,
    allValid: minLength && hasUpper && hasLower && hasDigit && hasSpecial,
  };
}

export const passwordPolicyValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const value = control.value as string | null | undefined;
  if (!value) {
    return null;
  }
  return evaluatePasswordPolicy(value).allValid ? null : { passwordPolicy: true };
};

export const passwordsMatchValidator: ValidatorFn = (
  group: AbstractControl,
): ValidationErrors | null => {
  const newPass = group.get('passwordNueva')?.value as string | undefined;
  const confirmPass = group.get('confirmarPassword')?.value as string | undefined;

  if (!newPass || !confirmPass) {
    return null;
  }
  return newPass === confirmPass ? null : { passwordMismatch: true };
};

export const newPasswordDifferentValidator: ValidatorFn = (
  group: AbstractControl,
): ValidationErrors | null => {
  const currentPass = group.get('passwordActual')?.value as string | undefined;
  const newPass = group.get('passwordNueva')?.value as string | undefined;

  if (!currentPass || !newPass) {
    return null;
  }
  return currentPass !== newPass ? null : { sameAsCurrentPassword: true };
};
