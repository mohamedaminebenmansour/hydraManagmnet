/**
 * Icons by meaning, never by drawing (FRONT-V2.md §5). An icon without a meaning in this file does not exist.
 * The type makes a wrong name a build error: before, a wrong PrimeIcons name showed nothing, without any message.
 */
export const ICONS = {
  // places
  home: 'pi-home', site: 'pi-building', map: 'pi-map', here: 'pi-map-marker', line: 'pi-arrows-h', evening: 'pi-moon', pieces: 'pi-th-large', buy: 'pi-shopping-cart', stock: 'pi-box', money: 'pi-wallet', settings: 'pi-cog',
  // money
  pay: 'pi-arrow-circle-up', receive: 'pi-arrow-circle-down', transfer: 'pi-arrow-right-arrow-left', bank: 'pi-credit-card',
  // states
  ok: 'pi-check-circle', none: 'pi-circle', waiting: 'pi-clock', late: 'pi-exclamation-triangle', refused: 'pi-times-circle', info: 'pi-info-circle',
  // actions
  add: 'pi-plus', approve: 'pi-check', search: 'pi-search', retry: 'pi-refresh', send: 'pi-send', close: 'pi-times', open: 'pi-chevron-right', back: 'pi-arrow-left', download: 'pi-download',
  up: 'pi-arrow-up', filter: 'pi-sliders-h', redo: 'pi-replay', count: 'pi-calculator', sign: 'pi-pencil',
  more: 'pi-chevron-down', menu: 'pi-bars', signIn: 'pi-sign-in', signOut: 'pi-power-off', export: 'pi-file-excel',
  narrow: 'pi-angle-double-left', widen: 'pi-angle-double-right',
  save: 'pi-save', link: 'pi-link', stop: 'pi-ban', copy: 'pi-copy', call: 'pi-phone', key: 'pi-key',
  // things
  todo: 'pi-inbox', bell: 'pi-bell', person: 'pi-user', document: 'pi-file', photo: 'pi-camera', voice: 'pi-microphone', ticket: 'pi-receipt', history: 'pi-history',
  delivery: 'pi-truck', work: 'pi-hammer', problem: 'pi-megaphone', month: 'pi-calendar', empty: 'pi-inbox', busy: 'pi-spinner',
  fuel: 'pi-bolt', board: 'pi-chart-bar', pdf: 'pi-file-pdf', forecast: 'pi-chart-line', remove: 'pi-trash', taxes: 'pi-percentage', folder: 'pi-folder',
  // checks: each one its own sign, `count` is only for counting money (T138)
  test: 'pi-gauge', start: 'pi-flag', price: 'pi-tag', team: 'pi-users', market: 'pi-file-edit', sort: 'pi-tags', compare: 'pi-equals', claim: 'pi-comments',
  // who may do what
  rights: 'pi-shield', private: 'pi-lock', read: 'pi-eye', manage: 'pi-briefcase', upload: 'pi-upload',
} as const;

export type IconName = keyof typeof ICONS;
