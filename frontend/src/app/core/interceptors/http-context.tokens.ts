import { HttpContextToken } from '@angular/common/http';

/**
 * Evita que httpErrorInterceptor muestre snackbars globales cuando el llamador
 * (por ejemplo, inicialización silenciosa de sesión) maneja el estado por su cuenta.
 */
export const SKIP_ERROR_TOAST = new HttpContextToken<boolean>(() => false);
