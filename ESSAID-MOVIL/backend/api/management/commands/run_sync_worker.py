from django.core.management.base import BaseCommand
from django.db import close_old_connections
from api.sync_queue import process_one
import time


class Command(BaseCommand):
    help='Procesa reconciliaciones hospitalarias autorizadas sin almacenar tokens de usuarios.'
    def add_arguments(self,parser):parser.add_argument('--once',action='store_true')
    def handle(self,*args,**options):
        while True:
            close_old_connections()
            try:processed=process_one()
            except Exception as error:
                self.stderr.write('Reconciliación pendiente: '+type(error).__name__)
                processed=False
            if options['once']:break
            if not processed:time.sleep(5)
