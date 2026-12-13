"""Sample the rendered model for launchers, which can't start AnimatedImageDrawable."""
from pathlib import Path
from PIL import Image

res = Path(__file__).resolve().parents[1] / 'app/src/main/res'
for rank, size in [('pip', 160), ('tide', 112)]:
    rows = ['<ViewFlipper xmlns:android="http://schemas.android.com/apk/res/android"',
            '    android:layout_width="match_parent" android:layout_height="match_parent"',
            '    android:importantForAccessibility="noHideDescendants" android:autoStart="true" android:flipInterval="150">']
    sequence = ('idle', 'wink', 'dance', 'wave') if rank == 'pip' else ('bubble', 'idle', 'wave')
    for animation in sequence:
        with Image.open(res / 'raw' / f'{rank}_{animation}.webp') as clip:
            for i in range(0, clip.n_frames, 3):
                clip.seek(i)
                name = f'widget_{rank}_{animation}_{i:02}'
                clip.convert('RGBA').resize((size, size), Image.Resampling.LANCZOS).save(
                    res / 'drawable-nodpi' / f'{name}.webp', quality=82)
                rows.append(f'    <ImageView android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/{name}"/>')
    (res / 'layout' / f'widget_{rank}_motion.xml').write_text('\n'.join(rows + ['</ViewFlipper>', '']))
