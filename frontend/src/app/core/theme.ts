import { definePreset } from '@primeuix/themes';
import base from '@primeuix/themes/aura/base';

/**
 * PrimeNG dressed once with the HYDRA tokens (src/styles/_tokens.scss). Only semantic tokens: no component is styled here.
 * The main colour is the brand, because green means « validé » (DESIGN-RULES.md §4). No colour number here: it is written once, in the tokens (T49).
 */
const BRAND = {
  50: 'var(--hy-brand-50)', 100: 'var(--hy-brand-100)', 200: 'var(--hy-brand-200)', 300: 'var(--hy-brand-300)', 400: 'var(--hy-brand-400)',
  500: 'var(--hy-brand-500)', 600: 'var(--hy-brand-600)', 700: 'var(--hy-brand)', 800: 'var(--hy-brand-800)', 900: 'var(--hy-brand-900)',
  950: 'var(--hy-brand-950)',
};

export const HydraPreset = definePreset({ ...base, components: {} }, {
  semantic: {
    disabledOpacity: '0.75',          // T438: a control that is off is still read in the sun
    primary: BRAND,
    focusRing: { width: '3px', style: 'solid', color: '{primary.600}', offset: '2px' },
    colorScheme: {
      light: {
        primary: {
          color: '{primary.700}', contrastColor: 'var(--hy-on-brand)', hoverColor: '{primary.800}', activeColor: '{primary.900}',
        },
      },
    },
  },
});
