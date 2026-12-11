import { describe, expect, it } from 'vitest';
import { KEY_STEP_PX, PANEL_AXES, initialPanelSize, sizeAfterDrag, sizeAfterKey } from './panelResize.js';

describe('sizeAfterDrag', () => {
  it('grows when the pointer moves left of where the drag started', () => {
    expect(sizeAfterDrag('width', 400, 500, 450)).toBe(450);
  });

  it('shrinks when the pointer moves right', () => {
    expect(sizeAfterDrag('width', 400, 500, 540)).toBe(360);
  });

  it('never leaves the axis limits', () => {
    expect(sizeAfterDrag('width', 400, 500, -5000)).toBe(PANEL_AXES.width.max);
    expect(sizeAfterDrag('height', 400, 500, 5000)).toBe(PANEL_AXES.height.min);
  });
});

describe('sizeAfterKey', () => {
  it('width grows on ArrowLeft and shrinks on ArrowRight', () => {
    expect(sizeAfterKey('width', 400, 'ArrowLeft')).toBe(400 + KEY_STEP_PX);
    expect(sizeAfterKey('width', 400, 'ArrowRight')).toBe(400 - KEY_STEP_PX);
  });

  it('height grows on ArrowUp and shrinks on ArrowDown', () => {
    expect(sizeAfterKey('height', 400, 'ArrowUp')).toBe(400 + KEY_STEP_PX);
    expect(sizeAfterKey('height', 400, 'ArrowDown')).toBe(400 - KEY_STEP_PX);
  });

  it('Home and End jump to the limits', () => {
    expect(sizeAfterKey('width', 500, 'Home')).toBe(PANEL_AXES.width.min);
    expect(sizeAfterKey('height', 500, 'End')).toBe(PANEL_AXES.height.max);
  });

  it('clamps at the limits', () => {
    expect(sizeAfterKey('width', PANEL_AXES.width.max, 'ArrowLeft')).toBe(PANEL_AXES.width.max);
    expect(sizeAfterKey('width', PANEL_AXES.width.min, 'ArrowRight')).toBe(PANEL_AXES.width.min);
  });

  it('ignores keys that do not belong to the axis', () => {
    expect(sizeAfterKey('width', 400, 'ArrowUp')).toBeNull();
    expect(sizeAfterKey('height', 400, 'Enter')).toBeNull();
  });
});

describe('initialPanelSize', () => {
  it('starts inside the limits', () => {
    const { width, height } = initialPanelSize();
    expect(width).toBeGreaterThanOrEqual(PANEL_AXES.width.min);
    expect(height).toBeLessThanOrEqual(PANEL_AXES.height.max);
  });
});
