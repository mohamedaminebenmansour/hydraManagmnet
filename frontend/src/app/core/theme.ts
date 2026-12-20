import { definePreset } from '@primeuix/themes';
import Aura from '@primeuix/themes/aura';

/**
 * PrimeNG dressed once with the HYDRA tokens (src/styles/_tokens.scss). Only semantic tokens: no component is styled here.
 * The main colour is the brand, because green means « validé » (DESIGN-RULES.md §4).
 */
const BRAND = {
  50: '#f1f8fc', 100: '#e3f1f9', 200: '#bfe1f3', 300: '#8ccbe9', 400: '#4badd9', 500: '#1a8ec4',
  600: '#0a7ab0', 700: '#0369a1', 800: '#075985', 900: '#0b4a6e', 950: '#082f49',
};

export const HydraPreset = definePreset(Aura, {
  semantic: {
    primary: BRAND,
    focusRing: { width: '2px', style: 'solid', color: '{primary.600}', offset: '2px' },
    colorScheme: {
      light: {
        primary: {
          color: '{primary.700}', contrastColor: '#ffffff', hoverColor: '{primary.800}', activeColor: '{primary.900}',
        },
      },
    },
  },
});
