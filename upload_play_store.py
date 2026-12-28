#!/usr/bin/env python3
import argparse
from pathlib import Path
import re
import socket
import sys
from google.oauth2.service_account import Credentials
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload

socket.setdefaulttimeout(300)


def current_notes(root):
    """Return the version code and both Google Play translations for this build."""
    gradle = (root / 'app/build.gradle').read_text(encoding='utf-8')
    name = re.search(r'^\s*versionName\s+"([^"]+)"', gradle, re.M)
    code = re.search(r'^\s*versionCode\s+(\d+)', gradle, re.M)
    if not name or not code:
        raise ValueError('No se encontró la versión en app/build.gradle.')
    notes = root / f'RELEASE_NOTES_v{name[1]}.md'
    if list(root.glob('RELEASE_NOTES*.md')) != [notes]:
        raise ValueError(f'Solo debe existir la nota de versión {notes.name}.')
    text = notes.read_text(encoding='utf-8')
    if not text.startswith('# ') or not text.splitlines()[0].endswith(f' {name[1]} · versionCode {code[1]}'):
        raise ValueError(f'La versión de {notes.name} no coincide con Gradle.')
    github, sep, play = text.partition('\n## Google Play\n')
    if not sep or '\n## GitHub Releases\n' not in github:
        raise ValueError('Falta una sección de GitHub Releases o Google Play.')
    translations = []
    for language in ('Español', 'English'):
        heading = f'### {language}\n'
        if github.count(heading) != 1 or play.count(heading) != 1:
            raise ValueError(f'Revisa la traducción {language} de {notes.name}.')
        value = play.split(heading)[1].split('\n#', 1)[0].strip()
        if not value.startswith('- ') or len(value) > 500:
            raise ValueError(f'Revisa las viñetas y la longitud de la nota en {language}.')
        translations.append(value)
    return code[1], *translations


def main():
    parser = argparse.ArgumentParser(description="Upload AAB to Google Play Store")
    parser.add_argument('--package_name', required=True, help='The package name of the app')
    parser.add_argument('--aab_path', required=True, help='Path to the .aab file')
    parser.add_argument('--service_account_json', required=True, help='Path to the service account JSON file')
    parser.add_argument('--track', default='production', help='The track to release on (e.g., production, beta, alpha, internal)')
    parser.add_argument('--release_notes', default='', help='Structured release notes for Spanish (es-419 and es-ES) using multiline bullet points (- Item)')
    parser.add_argument('--release_notes_en', default='', help='Structured release notes for English (en-US) using multiline bullet points (- Item)')
    parser.add_argument('--dry-run', '--dry_run', action='store_true', help='Validate upload and track assignment without committing')

    args = parser.parse_args()
    notes_code = None
    if not args.release_notes and not args.release_notes_en:
        try:
            notes_code, args.release_notes, args.release_notes_en = current_notes(Path(__file__).resolve().parent)
        except (OSError, ValueError) as error:
            parser.error(str(error))

    scopes = ['https://www.googleapis.com/auth/androidpublisher']
    credentials = Credentials.from_service_account_file(args.service_account_json, scopes=scopes)
    service = build('androidpublisher', 'v3', credentials=credentials)

    print(f"Creating an edit for package {args.package_name}...")
    edit_request = service.edits().insert(body={}, packageName=args.package_name)
    result = edit_request.execute()
    edit_id = result['id']

    try:
        print(f"Uploading AAB {args.aab_path}...")
        media = MediaFileUpload(args.aab_path, mimetype='application/octet-stream', resumable=True)
        bundle_response = service.edits().bundles().upload(
            editId=edit_id,
            packageName=args.package_name,
            media_body=media
        ).execute()

        version_code = bundle_response['versionCode']
        if notes_code and str(version_code) != notes_code:
            raise ValueError(f'El AAB usa versionCode {version_code} y la nota corresponde a {notes_code}.')
        print(f"Successfully uploaded AAB with version code: {version_code}")

        print(f"Assigning AAB to track '{args.track}'...")

        release_notes_list = []
        if args.release_notes:
            release_notes_list.append({'language': 'es-419', 'text': args.release_notes})
            release_notes_list.append({'language': 'es-ES', 'text': args.release_notes})

        en_notes = args.release_notes_en if args.release_notes_en else args.release_notes
        if en_notes:
            release_notes_list.append({'language': 'en-US', 'text': en_notes})

        track_release = {
            'track': args.track,
            'releases': [{
                'name': f"Release {version_code}",
                'versionCodes': [version_code],
                'status': 'completed',
                'releaseNotes': release_notes_list
            }]
        }

        service.edits().tracks().update(
            editId=edit_id,
            packageName=args.package_name,
            track=args.track,
            body=track_release
        ).execute()

        if args.dry_run:
            print("Validating the edit (dry-run mode)...")
            service.edits().validate(editId=edit_id, packageName=args.package_name).execute()
            print("Validation successful! Deleting edit to avoid committing.")
            service.edits().delete(editId=edit_id, packageName=args.package_name).execute()
            print("Dry-run completed successfully.")
            return

        print("Committing the edit...")
        service.edits().commit(editId=edit_id, packageName=args.package_name).execute()
        print("Release successfully published to Google Play!")

    except Exception as e:
        print(f"An error occurred: {e}")
        print("Reverting the edit...")
        service.edits().delete(editId=edit_id, packageName=args.package_name).execute()
        sys.exit(1)

if __name__ == '__main__':
    main()
