export const KEY_STEP_PX = 24;

// The chat panel is anchored bottom-right, so it grows when its left/top edge moves away.
export const PANEL_AXES = {
  width: { min: 320, max: 900, initial: 380, growKey: 'ArrowLeft', shrinkKey: 'ArrowRight' },
  height: { min: 300, max: 820, initial: 520, growKey: 'ArrowUp', shrinkKey: 'ArrowDown' }
};

const clampToAxis = (axis, size) => Math.min(Math.max(size, PANEL_AXES[axis].min), PANEL_AXES[axis].max);

export const initialPanelSize = () => ({ width: PANEL_AXES.width.initial, height: PANEL_AXES.height.initial });

export const sizeAfterDrag = (axis, startSize, startPointer, pointer) =>
  clampToAxis(axis, startSize + (startPointer - pointer));

/** New size for a resize key press, or null when the key does not resize this axis. */
export function sizeAfterKey(axis, size, key) {
  const { growKey, shrinkKey, min, max } = PANEL_AXES[axis];
  switch (key) {
    case growKey: return clampToAxis(axis, size + KEY_STEP_PX);
    case shrinkKey: return clampToAxis(axis, size - KEY_STEP_PX);
    case 'Home': return min;
    case 'End': return max;
    default: return null;
  }
}
